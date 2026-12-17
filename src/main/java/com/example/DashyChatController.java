// Package declaration for the application
package com.example;

// Import ResponseEntity for HTTP response wrapping
import org.springframework.http.ResponseEntity;
// Import PostMapping annotation for mapping HTTP POST requests
import org.springframework.web.bind.annotation.PostMapping;
// Import RequestBody annotation for binding request body
import org.springframework.web.bind.annotation.RequestBody;
// Import RestController annotation for RESTful web services
import org.springframework.web.bind.annotation.RestController;

// Import Map for creating response objects
import java.util.Map;

// Mark this class as a REST controller
@RestController
// Controller for handling Dashy chat API requests
public class DashyChatController {
    // Service dependency for chat logic
    private final DashyChatService dashyChatService;

    // Constructor for dependency injection
    public DashyChatController(DashyChatService dashyChatService) {
        // Inject the Dashy chat service
        this.dashyChatService = dashyChatService;
    }

    // Map POST requests to /api/dashy/chat endpoint
    @PostMapping("/api/dashy/chat")
    // Endpoint to handle chat messages with Dashy
    public ResponseEntity<?> chat(@RequestBody Map<String, Object> body) {
        try {
            // Extract message from request body
            Object message = body == null ? null : body.get("message");
            // Extract conversation history from request body
            Object history = body == null ? null : body.get("history");
            // Call service to get chat reply
            String reply = dashyChatService.chat(message == null ? null : String.valueOf(message), history);
            // Return successful response with reply
            return ResponseEntity.ok(Map.of("reply", reply));
        } catch (IllegalArgumentException e) {
            // Return bad request for invalid arguments
            return badRequest(e.getMessage());
        } catch (Exception e) {
            // Return internal server error for unexpected exceptions
            return ResponseEntity.internalServerError().body(Map.of(
                "error", "Dashy chat failed: " + e.getMessage()
            ));
        }
    }

    // Helper method to create bad request responses
    private ResponseEntity<Map<String, String>> badRequest(String message) {
        // Return 400 bad request with error message
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
