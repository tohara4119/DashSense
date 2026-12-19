package com.example;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * REST controller for handling video analysis API requests.
 * <p>
 * This controller provides an endpoint for analyzing driving behavior in video files
 * using the Google Gemini AI service. The analysis includes an overall driving score
 * and category-specific assessments for turning, acceleration, braking, and following distance.
 * </p>
 */
@RestController
public class VideoAnalysisController {

    private final VideoAnalysisService videoAnalysisService;

    /**
     * Constructs a new VideoAnalysisController with the required service dependency.
     *
     * @param videoAnalysisService the service for video analysis logic
     */
    public VideoAnalysisController(VideoAnalysisService videoAnalysisService) {
        this.videoAnalysisService = videoAnalysisService;
    }

    /**
     * Analyzes an uploaded video file for driving behavior.
     *
     * @param video the multipart video file to analyze
     * @return a ResponseEntity containing the analysis result and filename, or an error message
     */
    @PostMapping(value = "/api/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> analyze(@RequestParam("video") MultipartFile video) {
        try {
            if (video == null || video.isEmpty()) {
                return badRequest("Please choose a video file to analyze.");
            }

            String filename = video.getOriginalFilename() == null ? "video" : video.getOriginalFilename();
            String analysis = videoAnalysisService.analyze(video.getBytes(), filename, video.getContentType());
            return ResponseEntity.ok(Map.of(
                "analysis", analysis,
                "filename", filename
            ));
        } catch (IllegalArgumentException e) {
            return badRequest(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "error", "Video analysis failed: " + e.getMessage()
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
