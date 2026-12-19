package com.example;

import com.google.genai.Client;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.google.genai.types.HttpOptions;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Scanner;

/**
 * Interactive command-line chat application for Google Gemini AI.
 * <p>
 * This application provides a console-based interface for chatting with the
 * Gemini AI model. It supports text prompts, video analysis for driving behavior,
 * and listing available models.
 * </p>
 */
public class GeminiChat {

    /**
     * Main entry point for the Gemini Chat application.
     *
     * @param args command line arguments (not used)
     */
    public static void main(String[] args) {
        String apiKey = System.getenv("GOOGLE_GEMINI_API_KEY");
        if (apiKey == null || apiKey.isEmpty()) {
            System.err.println("Error: GOOGLE_GEMINI_API_KEY environment variable not set.");
            System.err.println("Set it on Windows: set GOOGLE_GEMINI_API_KEY=your_api_key");
            System.err.println("Set it on Linux/Mac: export GOOGLE_GEMINI_API_KEY=your_api_key");
            System.exit(1);
        }

        Client client = Client.builder()
            .apiKey(apiKey)
            .httpOptions(HttpOptions.builder().apiVersion("v1beta").build())
            .build();
        Scanner scanner = new Scanner(System.in);

        System.out.println("=== Gemini Chat (gemini-3.5-flash-lite) ===");
        System.out.println("Type 'exit' or 'quit' to end the conversation.");
        System.out.println("Type '/video <path>' to analyze driving behavior in a video file.");
        System.out.println("Type '/models' to list available models.\n");

        while (true) {
            System.out.print("You: ");
            String userInput = scanner.nextLine().trim();
            
            if (userInput.startsWith("\"") && userInput.endsWith("\"")) {
                userInput = userInput.substring(1, userInput.length() - 1);
            }

            if (userInput.equalsIgnoreCase("exit") || userInput.equalsIgnoreCase("quit")) {
                System.out.println("Goodbye!");
                break;
            }

            if (userInput.isEmpty()) {
                continue;
            }

            try {
                if (userInput.equals("/models")) {
                    listModels(client);
                    continue;
                }

                System.out.print("Gemini: ");
                long startTime = System.currentTimeMillis();
                GenerateContentResponse response;

                if (userInput.startsWith("/video ")) {
                    String videoPath = userInput.substring(7).trim();
                    response = analyzeVideo(client, videoPath);
                } else {
                    response = client.models.generateContent("gemini-3.5-flash-lite", userInput, null);
                }

                long endTime = System.currentTimeMillis();
                System.out.println(response.text());
                System.out.println("(Response time: " + (endTime - startTime) + "ms)\n");
            } catch (Exception e) {
                System.err.println("Error: " + e.getMessage());
                e.printStackTrace();
            }
        }

        scanner.close();
    }

    /**
     * Analyzes driving behavior in a video file using Gemini AI.
     *
     * @param client the Gemini AI client
     * @param videoPath the path to the video file to analyze
     * @return the generated content response with driving behavior analysis
     * @throws Exception if the video file cannot be read or analyzed
     */
    private static GenerateContentResponse analyzeVideo(Client client, String videoPath) throws Exception {
        if (!Files.exists(Paths.get(videoPath))) {
            throw new IllegalArgumentException("Video file not found: " + videoPath);
        }

        String mimeType = Files.probeContentType(Paths.get(videoPath));
        if (mimeType == null || (!mimeType.startsWith("video/") && !mimeType.equals("application/octet-stream"))) {
            throw new IllegalArgumentException("File is not a video: " + videoPath);
        }

        byte[] videoBytes = Files.readAllBytes(Paths.get(videoPath));

        Part videoPart = Part.fromBytes(
            videoBytes,
            "video/" + getVideoExtension(videoPath)
        );

        Part textPart = Part.fromText("""
                Analyze this video as a driving-behavior assessment.
                If the video does not clearly show a vehicle being driven, state that the categories cannot be assessed.

                For each category below, assign exactly one clear category: Safe, Caution, or Risky.
                Base the assessment only on visible evidence and include timestamps when possible.

                Required format:
                Turning: [Safe/Caution/Risky] - brief evidence-based explanation
                Acceleration: [Safe/Caution/Risky] - brief evidence-based explanation
                Braking: [Safe/Caution/Risky] - brief evidence-based explanation
                Following Distance: [Safe/Caution/Risky] - brief evidence-based explanation
                """);

        Content content = Content.fromParts(textPart, videoPart);

        return client.models.generateContent("gemini-3.5-flash-lite", content, null);
    }

    /**
     * Extracts the file extension from a video file path.
     *
     * @param filePath the path to the video file
     * @return the video file extension (e.g., "mp4", "mov")
     */
    private static String getVideoExtension(String filePath) {
        String fileName = filePath.toLowerCase();
        if (fileName.endsWith(".mp4")) return "mp4";
        if (fileName.endsWith(".mov")) return "mov";
        if (fileName.endsWith(".avi")) return "avi";
        if (fileName.endsWith(".webm")) return "webm";
        if (fileName.endsWith(".mkv")) return "mkv";
        return "mp4";
    }

    /**
     * Lists all available Gemini models from the API.
     *
     * @param client the Gemini AI client
     */
    private static void listModels(Client client) {
        try {
            System.out.println("Available models:");
            var models = client.models.list(null);
            for (var model : models) {
                System.out.println("  - " + model.name());
            }
            System.out.println();
        } catch (Exception e) {
            System.err.println("Error listing models: " + e.getMessage());
        }
    }
}
