// Package declaration for the application
package com.example;

// Import MediaType for specifying content types
import org.springframework.http.MediaType;
// Import ResponseEntity for HTTP response wrapping
import org.springframework.http.ResponseEntity;
// Import PostMapping annotation for mapping HTTP POST requests
import org.springframework.web.bind.annotation.PostMapping;
// Import RequestParam annotation for binding request parameters
import org.springframework.web.bind.annotation.RequestParam;
// Import RestController annotation for RESTful web services
import org.springframework.web.bind.annotation.RestController;
// Import MultipartFile for handling file uploads
import org.springframework.web.multipart.MultipartFile;

// Import List for collection of detection results
import java.util.List;
// Import Map for creating response objects
import java.util.Map;

// Mark this class as a REST controller
@RestController
// Controller for handling Ultralytics object detection API requests
public class UltralyticsController {
    // Service dependency for object detection logic
    private final UltralyticsService ultralyticsService;

    // Constructor for dependency injection
    public UltralyticsController(UltralyticsService ultralyticsService) {
        // Inject the Ultralytics service
        this.ultralyticsService = ultralyticsService;
    }

    // Map POST requests to /api/ultralytics/detect endpoint for multipart form data
    @PostMapping(value = "/api/ultralytics/detect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    // Endpoint to detect objects in uploaded image files
    public ResponseEntity<?> detect(@RequestParam("image") MultipartFile image) {
        try {
            // Check if image file is null or empty
            if (image == null || image.isEmpty()) {
                // Return bad request response if no file provided
                return ResponseEntity.badRequest().body(Map.of("error", "Please choose an image file to analyze."));
            }

            // Call service to detect objects in the image
            List<UltralyticsService.Detection> detections = ultralyticsService.detect(image.getBytes());
            // Return successful response with detection results
            return ResponseEntity.ok(Map.of("detections", detections));
        } catch (IllegalStateException e) {
            // Extract error message
            String message = e.getMessage();
            // Check if error is due to missing configuration
            if (message.contains("No Ultralytics endpoint configured") || message.contains("ULTRALYTICS_API_KEY")) {
                // Return service unavailable with configuration instructions
                return ResponseEntity.status(503).body(Map.of("error", 
                    "Object detection is not configured. Please set ULTRALYTICS_API_KEY and ULTRALYTICS_MODEL environment variables, or configure ultralytics.api-key and ultralytics.model in application.properties."));
            }
            // Return bad request for other illegal state errors
            return ResponseEntity.badRequest().body(Map.of("error", message));
        } catch (RuntimeException e) {
            // Extract error message
            String message = e.getMessage();
            // Check if it's an API error from Ultralytics
            if (message != null && message.startsWith("Ultralytics API error")) {
                return ResponseEntity.status(502).body(Map.of("error", "Ultralytics API returned an error: " + message));
            }
            // Return internal server error for other runtime exceptions
            return ResponseEntity.internalServerError().body(Map.of("error", "Detection failed: " + message));
        } catch (Exception e) {
            // Return internal server error for unexpected exceptions
            return ResponseEntity.internalServerError().body(Map.of("error", "Detection failed: " + e.getMessage()));
        }
    }
}
