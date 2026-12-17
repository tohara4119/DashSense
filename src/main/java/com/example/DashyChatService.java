// Package declaration for the application
package com.example;

// Import Google AI Client for API interactions
import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
// Import GenerateContentResponse for API response handling
import com.google.genai.types.GenerateContentResponse;
// Import HttpOptions for configuring HTTP requests
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
// Import Value annotation for property injection
import org.springframework.beans.factory.annotation.Value;
// Import Service annotation for Spring service components
import org.springframework.stereotype.Service;

// Import List for collection of history items
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.List;
// Import Map for history item structure
import java.util.Map;

// Mark this class as a Spring service
@Service
// Service for handling chat interactions with Dashy mascot
public class DashyChatService {
    private static final Logger LOGGER = Logger.getLogger(DashyChatService.class.getName());
    private static final int MAX_GENERATION_ATTEMPTS = 2;
    // Maximum allowed length for user messages
    private static final int MAX_MESSAGE_LENGTH = 2000;
    // Maximum number of history items to include in prompt
    private static final int MAX_HISTORY_ITEMS = 20;
    // Maximum length for each history item content
    private static final int MAX_HISTORY_CONTENT_LENGTH = 1200;

    // Google AI client instance
    private final Client client;
    // Model name to use for chat
    private final String model;

    // Constructor with model name injection
    public DashyChatService(@Value("${gemini.model:gemini-3.5-flash-lite}") String model) {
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
                    .timeout(45_000)
                    .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                    .build())
                .build();
        }
    }

    // Main method to process chat message
    public String chat(String message, Object history) {
        // Check if client was initialized (API key present)
        if (client == null) {
            throw new IllegalStateException("GOOGLE_GEMINI_API_KEY environment variable is not set.");
        }
        // Validate message is not empty
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Message is required.");
        }
        // Trim whitespace from message
        String trimmed = message.trim();
        // Validate message length
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Message is too long.");
        }

        // Record start time for performance tracking
        long startTime = System.currentTimeMillis();
        // Send request to Gemini API with built prompt
        GenerateContentResponse response;
        try {
            response = generateContentWithRetry(buildPrompt(trimmed, history));
        } catch (RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Gemini chat request failed (model=" + model + ")", e);
            throw e;
        }
        // Extract text response
        String reply = response.text();
        // Validate response is not empty
        if (reply == null || reply.isBlank()) {
            throw new IllegalStateException("Gemini returned an empty reply.");
        }
        // Calculate and log total processing time
        long totalTime = System.currentTimeMillis() - startTime;
        System.err.println("Gemini chat completed in " + totalTime + "ms");
        // Return trimmed reply
        return reply.trim();
    }

    private GenerateContentResponse generateContentWithRetry(String prompt) {
        int attempt = 1;
        while (true) {
            try {
                return client.models.generateContent(model, prompt, null);
            } catch (RuntimeException e) {
                if (!isRetryable(e) || attempt >= MAX_GENERATION_ATTEMPTS) {
                    throw e;
                }

                LOGGER.log(Level.WARNING, "Gemini chat attempt " + attempt + " failed; retrying.", e);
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

    private boolean isRetryable(RuntimeException exception) {
        if (exception instanceof GenAiIOException) {
            return true;
        }
        if (exception instanceof ApiException apiException) {
            int code = apiException.code();
            return code == 429 || code >= 500 && code < 600;
        }
        return false;
    }

    // Build the prompt with system instructions and conversation history
    private String buildPrompt(String message, Object history) {
        // Create string builder for prompt
        StringBuilder prompt = new StringBuilder();
        // Add system instructions for Dashy's personality
        prompt.append("You are Dashy, the cute driving-behavior mascot for DASHSENSE. ")
            .append("Speak warmly, briefly, and encouragingly like a friendly companion. ")
            .append("You can discuss driving safety, DASHSENSE features, and general car questions. ")
            .append("Gemini video analyses include evidence-based 0-100 driving scores; never invent, change, or recalculate a score, and do not present object-detection confidence as a driving score. ")
            .append("You cannot modify the website, UI, settings, analyses, reports, scores, categories, raw responses, or user data, and you cannot access trip footage. ")
            .append("If asked to change anything on the site or edit a report, say you can't and suggest the appropriate tab. ")
            .append("Keep replies under 80 words unless the user asks for detail.\n\n");
        // Append conversation history
        appendHistory(prompt, history);
        // Add current user message
        prompt.append("User: ").append(message).append("\nDashy:");
        // Return complete prompt string
        return prompt.toString();
    }

    // Append conversation history to the prompt
    private void appendHistory(StringBuilder prompt, Object history) {
        // Return if history is not a list
        if (!(history instanceof List<?> list)) {
            return;
        }
        // Calculate starting index to keep only recent history
        int start = Math.max(0, list.size() - MAX_HISTORY_ITEMS);
        // Iterate through history items
        for (int i = start; i < list.size(); i++) {
            // Get current history item
            Object item = list.get(i);
            // Skip if item is not a map
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            // Extract role and content from item
            Object roleObject = map.get("role");
            Object contentObject = map.get("content");
            // Convert to strings with trimming
            String role = roleObject == null ? "" : String.valueOf(roleObject).trim();
            String content = contentObject == null ? "" : String.valueOf(contentObject).trim();
            // Skip empty content
            if (content.isEmpty()) {
                continue;
            }
            // Truncate content if too long
            if (content.length() > MAX_HISTORY_CONTENT_LENGTH) {
                content = content.substring(0, MAX_HISTORY_CONTENT_LENGTH) + "…";
            }
            // Append user messages
            if (role.equalsIgnoreCase("user")) {
                prompt.append("User: ").append(content).append('\n');
            // Append Dashy/assistant/model responses
            } else if (role.equalsIgnoreCase("dashy") || role.equalsIgnoreCase("assistant") || role.equalsIgnoreCase("model")) {
                prompt.append("Dashy: ").append(content).append('\n');
            }
        }
        // Add newline if history was included
        if (start > 0 || !list.isEmpty()) {
            prompt.append('\n');
        }
    }
}
