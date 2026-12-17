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

// Import Map for creating response objects
import java.util.Map;

// Mark this class as a REST controller
@RestController
// Controller for handling video analysis API requests
public class VideoAnalysisController {
    // Service dependency for video analysis logic
    private final VideoAnalysisService videoAnalysisService;

    // Constructor for dependency injection
    public VideoAnalysisController(VideoAnalysisService videoAnalysisService) {
        // Inject the video analysis service
        this.videoAnalysisService = videoAnalysisService;
    }

    // Map POST requests to /api/analyze endpoint for multipart form data
    @PostMapping(value = "/api/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    // Endpoint to analyze uploaded video files
    public ResponseEntity<?> analyze(@RequestParam("video") MultipartFile video) {
        try {
            // Check if video file is null or empty
            if (video == null || video.isEmpty()) {
                // Return bad request response if no file provided
                return badRequest("Please choose a video file to analyze.");
            }

            // Get filename or use default "video" if null
            String filename = video.getOriginalFilename() == null ? "video" : video.getOriginalFilename();
            // Call service to analyze the video
            String analysis = videoAnalysisService.analyze(video.getBytes(), filename, video.getContentType());
            // Return successful response with analysis and filename
            return ResponseEntity.ok(Map.of(
                "analysis", analysis,
                "filename", filename
            ));
        } catch (IllegalArgumentException e) {
            // Return bad request for invalid arguments
            return badRequest(e.getMessage());
        } catch (Exception e) {
            // Return internal server error for unexpected exceptions
            return ResponseEntity.internalServerError().body(Map.of(
                "error", "Video analysis failed: " + e.getMessage()
            ));
        }
    }

    // Helper method to create bad request responses
    private ResponseEntity<Map<String, String>> badRequest(String message) {
        // Return 400 bad request with error message
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
