package com.example;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * REST controller for handling lane detection API requests.
 * <p>
 * This controller provides endpoints for detecting lanes in camera frames
 * and resetting the lane detection state. It uses OpenCV for image processing
 * to identify lane markings and detect lane departure.
 * </p>
 */
@RestController
public class LaneDetectionController {

    private final LaneDetectionService laneDetectionService;

    /**
     * Constructs a new LaneDetectionController with the required service dependency.
     *
     * @param laneDetectionService the service for lane detection logic
     */
    public LaneDetectionController(LaneDetectionService laneDetectionService) {
        this.laneDetectionService = laneDetectionService;
    }

    /**
     * Detects lanes in an uploaded camera frame image.
     *
     * @param image the multipart image file containing the camera frame
     * @return a ResponseEntity containing lane detection results or an error message
     */
    @PostMapping(value = "/api/lanes/detect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> detect(@RequestParam("image") MultipartFile image) {
        try {
            if (image == null || image.isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Camera frame is empty."));
            }
            return ResponseEntity.ok(laneDetectionService.detect(image.getBytes()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "error", "Lane detection failed: " + e.getMessage()
            ));
        }
    }

    /**
     * Resets the lane detection state.
     *
     * @return a ResponseEntity with HTTP 204 No Content status
     */
    @PostMapping("/api/lanes/reset")
    public ResponseEntity<Void> reset() {
        laneDetectionService.reset();
        return ResponseEntity.noContent().build();
    }
}
