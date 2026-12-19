package com.example;

import com.google.genai.Client;
import com.google.genai.errors.ApiException;
import com.google.genai.errors.GenAiIOException;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.List;
import java.util.Map;

/**
 * Service for handling chat interactions with the Dashy mascot.
 * <p>
 * Dashy is the driving-behavior mascot for DASHSENSE that provides warm, brief,
 * and encouraging responses about driving safety, DASHSENSE features, and general car questions.
 * This service uses the Google Gemini AI API to generate responses.
 * </p>
 */
@Service
public class DashyChatService {
    private static final Logger LOGGER = Logger.getLogger(DashyChatService.class.getName());
    private static final int MAX_GENERATION_ATTEMPTS = 2;
    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final int MAX_HISTORY_ITEMS = 20;
    private static final int MAX_HISTORY_CONTENT_LENGTH = 1200;

    private final Client client;
    private final String model;

    /**
     * Constructs a new DashyChatService with the specified model configuration.
     *
     * @param model the Gemini model name to use (defaults to gemini-3.5-flash-lite)
     */
    public DashyChatService(@Value("${gemini.model:gemini-3.5-flash-lite}") String model) {
        this.model = model;
        String apiKey = System.getenv("GOOGLE_GEMINI_API_KEY");
        if (apiKey != null) {
            apiKey = apiKey.trim();
        }
        if (apiKey == null || apiKey.isBlank()) {
            this.client = null;
        } else {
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

    /**
     * Processes a chat message and returns Dashy's response.
     *
     * @param message the user's message
     * @param history the conversation history (optional)
     * @return Dashy's response to the message
     * @throws IllegalStateException if the API key is not configured
     * @throws IllegalArgumentException if the message is empty or too long
     */
    public String chat(String message, Object history) {
        if (client == null) {
            throw new IllegalStateException("GOOGLE_GEMINI_API_KEY environment variable is not set.");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Message is required.");
        }
        String trimmed = message.trim();
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("Message is too long.");
        }

        long startTime = System.currentTimeMillis();
        GenerateContentResponse response;
        try {
            response = generateContentWithRetry(buildPrompt(trimmed, history));
        } catch (RuntimeException e) {
            LOGGER.log(Level.SEVERE, "Gemini chat request failed (model=" + model + ")", e);
            throw e;
        }
        String reply = response.text();
        if (reply == null || reply.isBlank()) {
            throw new IllegalStateException("Gemini returned an empty reply.");
        }
        long totalTime = System.currentTimeMillis() - startTime;
        System.err.println("Gemini chat completed in " + totalTime + "ms");
        return reply.trim();
    }

    /**
     * Generates content with retry logic for transient failures.
     *
     * @param prompt the prompt to send to the Gemini API
     * @return the generated content response
     */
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

    /**
     * Determines if an exception is retryable.
     *
     * @param exception the exception to check
     * @return true if the exception is retryable, false otherwise
     */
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

    /**
     * Builds the prompt with system instructions and conversation history.
     *
     * @param message the current user message
     * @param history the conversation history
     * @return the complete prompt string
     */
    private String buildPrompt(String message, Object history) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("You are Dashy, the cute driving-behavior mascot for DASHSENSE. ")
            .append("Speak warmly, briefly, and encouragingly like a friendly companion. ")
            .append("You can discuss driving safety, DASHSENSE features, and general car questions. ")
            .append("Gemini video analyses include evidence-based 0-100 driving scores; never invent, change, or recalculate a score, and do not present object-detection confidence as a driving score. ")
            .append("You cannot modify the website, UI, settings, analyses, reports, scores, categories, raw responses, or user data, and you cannot access trip footage. ")
            .append("If asked to change anything on the site or edit a report, say you can't and suggest the appropriate tab. ")
            .append("Keep replies under 80 words unless the user asks for detail.\n\n");
        appendHistory(prompt, history);
        prompt.append("User: ").append(message).append("\nDashy:");
        return prompt.toString();
    }

    /**
     * Appends conversation history to the prompt.
     *
     * @param prompt the StringBuilder to append history to
     * @param history the conversation history object
     */
    private void appendHistory(StringBuilder prompt, Object history) {
        if (!(history instanceof List<?> list)) {
            return;
        }
        int start = Math.max(0, list.size() - MAX_HISTORY_ITEMS);
        for (int i = start; i < list.size(); i++) {
            Object item = list.get(i);
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Object roleObject = map.get("role");
            Object contentObject = map.get("content");
            String role = roleObject == null ? "" : String.valueOf(roleObject).trim();
            String content = contentObject == null ? "" : String.valueOf(contentObject).trim();
            if (content.isEmpty()) {
                continue;
            }
            if (content.length() > MAX_HISTORY_CONTENT_LENGTH) {
                content = content.substring(0, MAX_HISTORY_CONTENT_LENGTH) + "…";
            }
            if (role.equalsIgnoreCase("user")) {
                prompt.append("User: ").append(content).append('\n');
            } else if (role.equalsIgnoreCase("dashy") || role.equalsIgnoreCase("assistant") || role.equalsIgnoreCase("model")) {
                prompt.append("Dashy: ").append(content).append('\n');
            }
        }
        if (start > 0 || !list.isEmpty()) {
            prompt.append('\n');
        }
    }
}
