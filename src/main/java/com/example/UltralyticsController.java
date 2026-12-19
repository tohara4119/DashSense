package com.example;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * REST controller for handling Ultralytics object detection API requests.
 * <p>
 * This controller provides an endpoint for detecting objects in uploaded images
 * using the Ultralytics platform. It supports custom YOLO models and deployment
 * endpoints for object detection.
 * </p>
 */
@RestController
public class UltralyticsController {

    private final UltralyticsService ultralyticsService;

    /**
     * Constructs a new UltralyticsController with the required service dependency.
     *
     * @param ultralyticsService the service for object detection logic
     */
    public UltralyticsController(UltralyticsService ultralyticsService) {
        this.ultralyticsService = ultralyticsService;
    }

    /**
     * Detects objects in an uploaded image file.
     *
     * @param image the multipart image file to analyze
     * @return a ResponseEntity containing detection results or an error message
     */
    @PostMapping(value = "/api/ultralytics/detect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> detect(@RequestParam("image") MultipartFile image) {
        try {
            if (image == null || image.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Please choose an image file to analyze."));
            }

            List<UltralyticsService.Detection> detections = ultralyticsService.detect(image.getBytes());
            return ResponseEntity.ok(Map.of("detections", detections));
        } catch (IllegalStateException e) {
            String message = e.getMessage();
            if (message.contains("No Ultralytics endpoint configured") || message.contains("ULTRALYTICS_API_KEY")) {
                return ResponseEntity.status(503).body(Map.of("error", 
                    "Object detection is not configured. Please set ULTRALYTICS_API_KEY and ULTRALYTICS_MODEL environment variables, or configure ultralytics.api-key and ultralytics.model in application.properties."));
            }
            return ResponseEntity.badRequest().body(Map.of("error", message));
        } catch (RuntimeException e) {
            String message = e.getMessage();
            if (message != null && message.startsWith("Ultralytics API error")) {
                return ResponseEntity.status(502).body(Map.of("error", "Ultralytics API returned an error: " + message));
            }
            return ResponseEntity.internalServerError().body(Map.of("error", "Detection failed: " + message));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("error", "Detection failed: " + e.getMessage()));
        }
    }
}
