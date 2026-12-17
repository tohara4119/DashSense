package com.example;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
public class LaneDetectionController {
    private final LaneDetectionService laneDetectionService;

    public LaneDetectionController(LaneDetectionService laneDetectionService) {
        this.laneDetectionService = laneDetectionService;
    }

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

    @PostMapping("/api/lanes/reset")
    public ResponseEntity<Void> reset() {
        laneDetectionService.reset();
        return ResponseEntity.noContent().build();
    }
}
