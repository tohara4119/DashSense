package com.example;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.Content;
import com.google.genai.types.File;
import com.google.genai.types.FileState;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.google.genai.types.Part;
import com.google.genai.types.UploadFileConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PreDestroy;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Service for analyzing videos using Google Gemini AI.
 * <p>
 * This service provides driving behavior analysis for video files using the Gemini AI model.
 * It supports both inline video uploads (for small files) and file upload API (for larger files).
 * The analysis includes an overall driving score and category-specific assessments.
 * </p>
 */
@Service
public class VideoAnalysisService {
    private static final Logger LOGGER = Logger.getLogger(VideoAnalysisService.class.getName());
    private static final int MAX_GENERATION_ATTEMPTS = 2;
    // Set of supported video file extensions
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("mp4", "mov", "avi", "webm", "mkv", "m4v");
    // Maximum size for inline video uploads in bytes (18MB)
    private static final long INLINE_VIDEO_LIMIT_BYTES = 18L * 1024 * 1024;

    // Google AI client instance
    private final Client client;
    // Model name to use for analysis
    private final String model;
    private final ThreadPoolExecutor fileCleanupExecutor = new ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(32),
        runnable -> {
            Thread thread = new Thread(runnable, "gemini-file-cleanup");
            thread.setDaemon(true);
            return thread;
        }
    );

    /**
     * Constructs a new VideoAnalysisService with the specified model configuration.
     *
     * @param model the Gemini model name to use (defaults to gemini-3.5-flash-lite)
     */
    public VideoAnalysisService(@Value("${gemini.model:gemini-3.5-flash-lite}") String model) {
        // Set the model name from configuration or default
        this.model = model;
        // Get API key from environment variable
        String apiKey = System.getenv("GOOGLE_GEMINI_API_KEY");
        // Trim whitespace from API key if present
        if (apiKey != null) {
            apiKey = apiKey.trim();
        }
        // Set client to null if API key is missing
        if (apiKey == null || apiKey.isBlank()) {
            this.client = null;
        } else {
            // Build and configure the Google AI client
            this.client = Client.builder()
                .apiKey(apiKey)
                .httpOptions(HttpOptions.builder()
                    .apiVersion("v1beta")
                    .timeout(300_000)
                    .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                    .build())
                .build();
        }
    }

    /**
     * Analyzes a video file for driving behavior.
     *
     * @param videoBytes the byte array containing the video data
     * @param filename the name of the video file
     * @param contentType the MIME type of the video
     * @return the analysis result as a formatted string
     * @throws IllegalStateException if the API key is not configured
     * @throws IllegalArgumentException if the video is empty or unsupported
     */
    public String analyze(byte[] videoBytes, String filename, String contentType) {
        // Check if client was initialized (API key present)
        if (client == null) {
            throw new IllegalStateException("GOOGLE_GEMINI_API_KEY environment variable is not set.");
        }
        // Validate video data is not empty
        if (videoBytes == null || videoBytes.length == 0) {
            throw new IllegalArgumentException("Video file is empty.");
        }

        // Extract file extension from filename
        String extension = getExtension(filename);
        // Validate file extension is supported
        if (!SUPPORTED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("Unsupported video type. Use MP4, MOV, AVI, WEBM, MKV, or M4V.");
        }

        // Determine MIME type for the video
        String mimeType = getVideoMimeType(extension, contentType);
        // Track uploaded file for cleanup
        File uploadedFile = null;
        // Part to hold video data
        Part videoPart;
        // Record start time for performance tracking
        long startTime = System.currentTimeMillis();
        
        try {
            // Use inline upload for small files, file upload for large files
            if (videoBytes.length <= INLINE_VIDEO_LIMIT_BYTES) {
                // Send video bytes directly in request
                videoPart = Part.fromBytes(videoBytes, mimeType);
            } else {
                // Upload file to Gemini and wait until it is ready for analysis
                uploadedFile = uploadVideoFile(videoBytes, filename, mimeType);
                File activeFile = waitForFileActive(uploadedFile);
                videoPart = Part.fromUri(
                    activeFile.uri().orElseThrow(() -> new IllegalStateException("Gemini file upload did not return a URI.")),
                    mimeType);
            }
            // Create text part with analysis prompt
            Part textPart = Part.fromText("""
                You are DASHSENSE, a driving-behavior analysis assistant.
                Analyze the uploaded video and return a concise summary, an overall driving score, and color-coded category findings.
                Numerical scores are for Gemini's video analysis only. Do not include object-detection confidence or Ultralytics metrics.
                Give the overall driving score as an integer from 0 to 100. Give each assessable category its own integer score from 0 to 100; use N/A for a category that cannot be assessed.

                If the video does not clearly show a vehicle being driven, say so and mark every category as Cannot Assess.

                Use this exact structure:
                SUMMARY: <2-4 sentence evidence-based overview of the drive>
                OVERALL_SCORE: <integer>/100
                TURNING: <Safe|Caution|Risky|Cannot Assess> | <integer>/100 or N/A - <brief evidence-based explanation>
                ACCELERATION: <Safe|Caution|Risky|Cannot Assess> | <integer>/100 or N/A - <brief evidence-based explanation>
                BRAKING: <Safe|Caution|Risky|Cannot Assess> | <integer>/100 or N/A - <brief evidence-based explanation>
                FOLLOWING_DISTANCE: <Safe|Caution|Risky|Cannot Assess> | <integer>/100 or N/A - <brief evidence-based explanation>

                Guidelines: Safe means consistently smooth and controlled; Caution means noticeable but manageable issues; Risky means abrupt, unsafe, or likely to endanger others. Align category labels with category scores: Safe 80-100, Caution 50-79, Risky 0-49. Base the assessment only on visible evidence, include timestamps when possible, and do not invent measurements. The overall score should summarize the assessable driving behavior; do not score categories that cannot be assessed.
            """);

            // Combine text and video parts into content
            Content content = Content.fromParts(textPart, videoPart);
            GenerateContentConfig config = GenerateContentConfig.builder()
                .maxOutputTokens(1024)
                .build();
            long requestStart = System.currentTimeMillis();
            LOGGER.info(() -> "Gemini analysis request started (model=" + model
                + ", inputBytes=" + videoBytes.length + ")");
            GenerateContentResponse response;
            try {
                response = generateContentWithRetry(content, config);
            } catch (RuntimeException e) {
                LOGGER.log(Level.SEVERE, "Gemini analysis request failed after "
                    + (System.currentTimeMillis() - requestStart) + "ms", e);
                throw e;
            }
            // Extract text response
            String analysis = response.text();
            // Validate response is not empty
            if (analysis == null || analysis.isBlank()) {
                throw new IllegalStateException("Gemini returned an empty analysis.");
            }
            // Calculate and log total processing time
            long totalTime = System.currentTimeMillis() - startTime;
            LOGGER.info(() -> "Gemini video analysis completed in " + totalTime + "ms");
            // Return trimmed analysis
            return analysis.trim();
        } finally {
            scheduleFileCleanup(uploadedFile);
        }
    }

    /**
     * Generates content with retry logic for transient failures.
     *
     * @param content the content to send to the Gemini API
     * @param config the generation configuration
     * @return the generated content response
     */
    private GenerateContentResponse generateContentWithRetry(Content content, GenerateContentConfig config) {
        int attempt = 1;
        while (true) {
            try {
                return client.models.generateContent(model, content, config);
            } catch (RuntimeException e) {
                if (!isRetryableGenerationError(e) || attempt >= MAX_GENERATION_ATTEMPTS) {
                    throw e;
                }

                LOGGER.log(Level.WARNING, "Gemini generation attempt " + attempt
                    + " failed; retrying.", e);
                try {
                    Thread.sleep(1_000L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    e.addSuppressed(interrupted);
                    throw e;
                }
                attempt++;
            }
        }
    }

    /**
     * Determines if an exception is retryable.
     *
     * @param exception the exception to check
     * @return true if the exception is retryable, false otherwise
     */
    private boolean isRetryableGenerationError(RuntimeException exception) {
        if (exception instanceof GenAiIOException) {
            return true;
        }
        if (exception instanceof ApiException apiException) {
            int code = apiException.code();
            return code == 429 || code >= 500 && code < 600;
        }
        return false;
    }

    /**
     * Stops the file cleanup executor when the bean is destroyed.
     */
    @PreDestroy
    private void stopFileCleanupExecutor() {
        fileCleanupExecutor.shutdown();
        try {
            if (!fileCleanupExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                fileCleanupExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            fileCleanupExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Schedules asynchronous cleanup of an uploaded file.
     *
     * @param uploadedFile the file to clean up
     */
    private void scheduleFileCleanup(File uploadedFile) {
        if (uploadedFile == null) {
            return;
        }

        uploadedFile.name().ifPresent(name -> {
            try {
                fileCleanupExecutor.execute(() -> {
                    try {
                        client.files.delete(name, null);
                    } catch (Exception e) {
                        System.err.println("Failed to delete temporary Gemini file: " + e.getMessage());
                    }
                });
            } catch (RejectedExecutionException e) {
                System.err.println("Could not queue temporary Gemini file cleanup: " + e.getMessage());
            }
        });
    }

    /**
     * Uploads a video file to the Gemini API.
     *
     * @param videoBytes the video data to upload
     * @param filename the display name for the file
     * @param mimeType the MIME type of the video
     * @return the uploaded file metadata
     */
    private File uploadVideoFile(byte[] videoBytes, String filename, String mimeType) {
        // Configure upload with MIME type and display name
        UploadFileConfig uploadConfig = UploadFileConfig.builder()
            .mimeType(mimeType)
            .displayName(filename)
            .build();
        // Upload the file bytes
        return client.files.upload(videoBytes, uploadConfig);
    }

    /**
     * Polls until an uploaded file becomes active (ready for analysis).
     *
     * @param file the uploaded file metadata
     * @return the active file metadata
     * @throws IllegalStateException if the file processing fails or times out
     */
    private File waitForFileActive(File file) {
        // Get file name from upload response
        String name = file.name()
            .orElseThrow(() -> new IllegalStateException("Gemini file upload did not return a name."));
        // Set deadline for processing (5 minutes)
        long deadline = System.currentTimeMillis() + 300_000;
        // Track current file state
        File current = file;
        // Count poll attempts
        long pollCount = 0;
        // Poll until deadline or file is active
        while (System.currentTimeMillis() < deadline) {
            // Get current file state
            FileState.Known state = current.state()
                .map(FileState::knownEnum)
                .orElse(FileState.Known.STATE_UNSPECIFIED);
            // Return file if processing is complete
            if (state == FileState.Known.ACTIVE) {
                System.err.println("Gemini file became ACTIVE after " + pollCount + " polls");
                return current;
            }
            // Throw error if processing failed
            if (state == FileState.Known.FAILED) {
                throw new IllegalStateException("Gemini could not process the uploaded video file.");
            }
            // Wait 1 second between polls
            try {
                Thread.sleep(1_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for Gemini file processing.", e);
            }
            // Increment poll counter
            pollCount++;
            // Refresh file state from API
            current = client.files.get(name, null);
        }
        // Throw error if timeout reached
        throw new IllegalStateException("Timed out waiting for Gemini to process the video file.");
    }

    /**
     * Extracts the file extension from a filename.
     *
     * @param filename the filename to extract from
     * @return the file extension in lowercase, or empty string if not found
     */
    private String getExtension(String filename) {
        // Return empty string if filename is null
        if (filename == null) {
            return "";
        }
        // Find last dot in filename
        int dotIndex = filename.lastIndexOf('.');
        // Return empty string if no dot or dot at end
        if (dotIndex < 0 || dotIndex == filename.length() - 1) {
            return "";
        }
        // Return extension in lowercase
        return filename.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Determines the MIME type for a video based on extension or content type.
     *
     * @param extension the file extension
     * @param contentType the provided content type header
     * @return the appropriate MIME type string
     */
    private String getVideoMimeType(String extension, String contentType) {
        // Use provided content type if valid
        if (contentType != null) {
            // Normalize content type string
            String normalized = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
            // Return if it's a video MIME type
            if (normalized.startsWith("video/")) {
                return normalized;
            }
        }
        // Map extension to MIME type
        return switch (extension) {
            case "mov" -> "video/quicktime";
            case "avi" -> "video/x-msvideo";
            case "webm" -> "video/webm";
            case "mkv" -> "video/x-matroska";
            case "m4v" -> "video/mp4";
            default -> "video/mp4";
        };
    }
}
