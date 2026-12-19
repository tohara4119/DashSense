package com.example;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * REST controller for handling Dashy chat API requests.
 * <p>
 * This controller provides an endpoint for interacting with the Dashy mascot,
 * which provides driving safety information and assistance through the
 * Google Gemini AI service.
 * </p>
 */
@RestController
public class DashyChatController {

    private final DashyChatService dashyChatService;

    /**
     * Constructs a new DashyChatController with the required service dependency.
     *
     * @param dashyChatService the service for handling chat logic
     */
    public DashyChatController(DashyChatService dashyChatService) {
        this.dashyChatService = dashyChatService;
    }

    /**
     * Handles chat messages with the Dashy mascot.
     *
     * @param body the request body containing the message and optional conversation history
     * @return a ResponseEntity containing the chat reply or an error message
     */
    @PostMapping("/api/dashy/chat")
    public ResponseEntity<?> chat(@RequestBody Map<String, Object> body) {
        try {
            Object message = body == null ? null : body.get("message");
            Object history = body == null ? null : body.get("history");
            String reply = dashyChatService.chat(message == null ? null : String.valueOf(message), history);
            return ResponseEntity.ok(Map.of("reply", reply));
        } catch (IllegalArgumentException e) {
            return badRequest(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "error", "Dashy chat failed: " + e.getMessage()
            ));
        }
    }

    /**
     * Creates a bad request response with an error message.
     *
     * @param message the error message to include in the response
     * @return a ResponseEntity with HTTP 400 status and error message
     */
    private ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
