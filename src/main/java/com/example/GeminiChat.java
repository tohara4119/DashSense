package com.example;

// Import Google AI client library for Gemini API
import com.google.genai.Client;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.google.genai.types.HttpOptions;

// Import Java file I/O classes for reading video files
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Scanner;

// Main class for interactive chat with Google Gemini AI
public class GeminiChat {
    public static void main(String[] args) {
        // Retrieve API key from environment variable
        String apiKey = System.getenv("GOOGLE_GEMINI_API_KEY");
        // Validate that API key is present
        if (apiKey == null || apiKey.isEmpty()) {
            System.err.println("Error: GOOGLE_GEMINI_API_KEY environment variable not set.");
            System.err.println("Set it on Windows: set GOOGLE_GEMINI_API_KEY=your_api_key");
            System.err.println("Set it on Linux/Mac: export GOOGLE_GEMINI_API_KEY=your_api_key");
            System.exit(1);
        }

        // Initialize Gemini client with API key
        Client client = Client.builder()
            .apiKey(apiKey)
            .httpOptions(HttpOptions.builder().apiVersion("v1beta").build())
            .build();
        // Create scanner for reading user input from console
        Scanner scanner = new Scanner(System.in);

        // Display welcome message and instructions
        System.out.println("=== Gemini Chat (gemini-3.5-flash-lite) ===");
        System.out.println("Type 'exit' or 'quit' to end the conversation.");
        System.out.println("Type '/video <path>' to analyze driving behavior in a video file.");
        System.out.println("Type '/models' to list available models.\n");

        // Main conversation loop - continues until user exits
        while (true) {
            System.out.print("You: ");
            String userInput = scanner.nextLine().trim();
            
            // Remove surrounding quotes if present (common when copying text)
            if (userInput.startsWith("\"") && userInput.endsWith("\"")) {
                userInput = userInput.substring(1, userInput.length() - 1);
            }

            // Check if user wants to exit the chat
            if (userInput.equalsIgnoreCase("exit") || userInput.equalsIgnoreCase("quit")) {
                System.out.println("Goodbye!");
                break;
            }

            // Skip empty input
            if (userInput.isEmpty()) {
                continue;
            }

            try {
                // Handle special command to list available models
                if (userInput.equals("/models")) {
                    listModels(client);
                    continue;
                }

                System.out.print("Gemini: ");
                // Record start time for measuring response duration
                long startTime = System.currentTimeMillis();
                GenerateContentResponse response;

                // Check if user wants to analyze a video file
                if (userInput.startsWith("/video ")) {
                    String videoPath = userInput.substring(7).trim();
                    response = analyzeVideo(client, videoPath);
                } else {
                    // Send text prompt to Gemini model
                    response = client.models.generateContent("gemini-3.5-flash-lite", userInput, null);
                }

                // Calculate and display response time
                long endTime = System.currentTimeMillis();
                System.out.println(response.text());
                System.out.println("(Response time: " + (endTime - startTime) + "ms)\n");
            } catch (Exception e) {
                // Handle and display any errors that occur
                System.err.println("Error: " + e.getMessage());
                e.printStackTrace();
            }
        }

        // Close scanner to release resources
        scanner.close();
    }

    // Analyzes driving behavior in a video file using Gemini AI
    private static GenerateContentResponse analyzeVideo(Client client, String videoPath) throws Exception {
        // Verify that the video file exists
        if (!Files.exists(Paths.get(videoPath))) {
            throw new IllegalArgumentException("Video file not found: " + videoPath);
        }

        // Check if the file is a valid video type
        String mimeType = Files.probeContentType(Paths.get(videoPath));
        if (mimeType == null || (!mimeType.startsWith("video/") && !mimeType.equals("application/octet-stream"))) {
            throw new IllegalArgumentException("File is not a video: " + videoPath);
        }

        // Read the entire video file into memory as bytes
        byte[] videoBytes = Files.readAllBytes(Paths.get(videoPath));

        // Create a Part containing the video data with proper MIME type
        Part videoPart = Part.fromBytes(
            videoBytes,
            "video/" + getVideoExtension(videoPath)
        );

        // Create a Part with the text prompt for categorized driving-behavior analysis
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

        // Combine text and video parts into a single Content object
        Content content = Content.fromParts(textPart, videoPart);

        // Send to Gemini model for video analysis
        return client.models.generateContent("gemini-3.5-flash-lite", content, null);
    }

    // Extracts the file extension from a video file path
    private static String getVideoExtension(String filePath) {
        // Convert to lowercase for case-insensitive comparison
        String fileName = filePath.toLowerCase();
        if (fileName.endsWith(".mp4")) return "mp4";
        if (fileName.endsWith(".mov")) return "mov";
        if (fileName.endsWith(".avi")) return "avi";
        if (fileName.endsWith(".webm")) return "webm";
        if (fileName.endsWith(".mkv")) return "mkv";
        // Default to mp4 if extension not recognized
        return "mp4";
    }

    // Lists all available Gemini models from the API
    private static void listModels(Client client) {
        try {
            System.out.println("Available models:");
            // Fetch list of models from the API
            var models = client.models.list(null);
            // Print each model name
            for (var model : models) {
                System.out.println("  - " + model.name());
            }
            System.out.println();
        } catch (Exception e) {
            System.err.println("Error listing models: " + e.getMessage());
        }
    }
}
