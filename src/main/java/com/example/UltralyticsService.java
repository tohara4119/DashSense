// Package declaration for the application
package com.example;

// Import JsonNode for JSON tree navigation
import com.fasterxml.jackson.databind.JsonNode;
// Import ObjectMapper for JSON parsing
import com.fasterxml.jackson.databind.ObjectMapper;
// Import HttpPost for HTTP POST requests
import org.apache.hc.client5.http.classic.methods.HttpPost;
// Import RequestConfig for HTTP client configuration
import org.apache.hc.client5.http.config.RequestConfig;
// Import MultipartEntityBuilder for multipart form data
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
// Import CloseableHttpClient for HTTP client
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
// Import CloseableHttpResponse for HTTP response
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
// Import HttpClients for HTTP client builder
import org.apache.hc.client5.http.impl.classic.HttpClients;
// Import PoolingHttpClientConnectionManager for connection pooling
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
// Import PoolingHttpClientConnectionManagerBuilder for connection manager builder
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
// Import ContentType for MIME type constants
import org.apache.hc.core5.http.ContentType;
// Import EntityUtils for response entity handling
import org.apache.hc.core5.http.io.entity.EntityUtils;
// Import Timeout for timeout configuration
import org.apache.hc.core5.util.Timeout;
// Import Value annotation for property injection
import org.springframework.beans.factory.annotation.Value;
// Import DisposableBean for cleanup on shutdown
import org.springframework.beans.factory.DisposableBean;
// Import Service annotation for Spring service components
import org.springframework.stereotype.Service;

// Import StandardCharsets for character encoding
import java.nio.charset.StandardCharsets;
// Import ArrayList for dynamic list
import java.util.ArrayList;
// Import List for collection interface
import java.util.List;

// Mark this class as a Spring service
@Service
// Service for object detection using Ultralytics API
public class UltralyticsService implements DisposableBean {
    // JSON object mapper for parsing responses
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // API key for Ultralytics authentication
    private final String apiKey;
    // API endpoint URL
    private final String endpoint;
    // Confidence threshold parameter
    private final String conf;
    // IoU (Intersection over Union) threshold parameter
    private final String iou;
    // Image size parameter
    private final String imgsz;
    // HTTP client for API requests
    private final CloseableHttpClient httpClient;
    // Connection manager for HTTP client pooling
    private final PoolingHttpClientConnectionManager connectionManager;

    // Constructor with configuration property injection
    public UltralyticsService(
            @Value("${ultralytics.api-key:#{null}}") String apiKey,
            @Value("${ultralytics.model:#{null}}") String model,
            @Value("${ultralytics.deployment:#{null}}") String deployment,
            @Value("${ultralytics.deployment-url:#{null}}") String deploymentUrl,
            @Value("${ultralytics.conf:0.25}") String conf,
            @Value("${ultralytics.iou:0.5}") String iou,
            @Value("${ultralytics.imgsz:#{null}}") String imgsz) {
        // Use property or environment variable for API key
        this.apiKey = apiKey != null ? apiKey : System.getenv("ULTRALYTICS_API_KEY");
        // Resolve the API endpoint from configuration
        this.endpoint = resolveEndpoint(deploymentUrl, deployment, model);
        // Set confidence threshold
        this.conf = conf;
        // Set IoU threshold
        this.iou = iou;
        // Set image size
        this.imgsz = imgsz;

        // Build connection manager with pooling
        this.connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setMaxConnTotal(20)
                .setMaxConnPerRoute(10)
                .build();

        // Configure request timeouts
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(Timeout.ofSeconds(30))
                .setConnectionRequestTimeout(Timeout.ofSeconds(30))
                .setResponseTimeout(Timeout.ofSeconds(120))
                .build();
        // Build HTTP client with connection manager and config
        this.httpClient = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .evictIdleConnections(Timeout.ofSeconds(30))
                .build();
    }

    // Resolve the Ultralytics API endpoint from configuration options
    private String resolveEndpoint(String deploymentUrl, String deployment, String model) {
        // Use deployment URL if provided directly
        if (deploymentUrl != null && !deploymentUrl.isBlank()) {
            return deploymentUrl;
        }

        // Build endpoint from deployment reference
        if (deployment != null && !deployment.isBlank()) {
            String[] parts = deployment.split("/", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("ULTRALYTICS_DEPLOYMENT must be in owner/deployment format");
            }
            return "https://platform.ultralytics.com/api/deployments/" + parts[0] + "/" + parts[1] + "/predict";
        }

        // Build endpoint from model reference
        if (model != null && !model.isBlank()) {
            String[] parts = model.split("/");
            if (parts.length != 3) {
                throw new IllegalArgumentException("ULTRALYTICS_MODEL must be in owner/project/model format");
            }
            return "https://platform.ultralytics.com/api/models/" + parts[0] + "/" + parts[1] + "/" + parts[2] + "/predict";
        }

        // Try environment variable for model
        String envModel = System.getenv("ULTRALYTICS_MODEL");
        if (envModel != null && !envModel.isBlank()) {
            String[] parts = envModel.split("/");
            if (parts.length != 3) {
                throw new IllegalArgumentException("ULTRALYTICS_MODEL must be in owner/project/model format");
            }
            return "https://platform.ultralytics.com/api/models/" + parts[0] + "/" + parts[1] + "/" + parts[2] + "/predict";
        }

        // Throw error if no endpoint configuration found
        throw new IllegalStateException("No Ultralytics endpoint configured. Set ULTRALYTICS_API_KEY and ULTRALYTICS_MODEL environment variables.");
    }

    // Detect objects in an image using Ultralytics API
    public List<Detection> detect(byte[] imageBytes) throws Exception {
        // Validate API key is set
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("ULTRALYTICS_API_KEY is not set");
        }

        // Send prediction request and parse response
        String responseBody = predict(httpClient, endpoint, apiKey, imageBytes, conf, iou, imgsz);
        // Parse detections from response body
        return parseDetections(responseBody);
    }

    // Send prediction request to Ultralytics API
    private String predict(CloseableHttpClient httpClient, String endpoint, String apiKey,
                          byte[] imageBytes, String conf, String iou, String imgsz) throws Exception {
        // Create HTTP POST request
        HttpPost post = new HttpPost(endpoint);
        // Set authorization header with bearer token
        post.setHeader("Authorization", "Bearer " + apiKey);


        // Build multipart form data
        MultipartEntityBuilder builder = MultipartEntityBuilder.create();
        // Add image file
        builder.addBinaryBody("file", imageBytes, ContentType.IMAGE_JPEG, "image.jpg");
        // Add confidence threshold
        builder.addTextBody("conf", conf);
        // Add IoU threshold
        builder.addTextBody("iou", iou);
        // Disable normalization
        builder.addTextBody("normalize", "false");
        // Set decimal precision
        builder.addTextBody("decimals", "2");
        // Add image size if specified
        if (imgsz != null && !imgsz.isBlank()) {
            builder.addTextBody("imgsz", imgsz);
        }
        // Set request entity
        post.setEntity(builder.build());

        // Execute request and handle response
        try (CloseableHttpResponse response = httpClient.execute(post)) {
            // Get HTTP status code
            int status = response.getCode();
            // Extract response body
            String body = response.getEntity() == null
                    ? ""
                    : EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
            // Throw error for non-success status
            if (status < 200 || status >= 300) {
                throw new RuntimeException("Ultralytics API error " + status + ": " + body);
            }
            // Return response body
            return body;
        }
    }

    // Parse detection results from JSON response
    private List<Detection> parseDetections(String responseBody) {
        // Create list for detections
        List<Detection> detections = new ArrayList<>();
        try {
            // Parse JSON response
            JsonNode root = MAPPER.readTree(responseBody);
            // Get images array
            JsonNode images = root.path("images");
            // Return empty list if no images
            if (!images.isArray() || images.isEmpty()) {
                return detections;
            }

            // Get results from first image
            JsonNode results = images.get(0).path("results");
            // Return empty list if no results
            if (!results.isArray()) {
                return detections;
            }

            // Parse each detection result
            for (JsonNode result : results) {
                // Extract object name
                String name = result.path("name").asText("unknown");
                // Extract confidence score
                double confidence = result.path("confidence").asDouble(0.0);
                // Get bounding box
                JsonNode box = result.path("box");
                
                // Create detection object
                Detection detection = new Detection();
                detection.name = name;
                detection.confidence = confidence;
                
                // Extract bounding box coordinates if present
                if (!box.isMissingNode()) {
                    detection.x1 = box.path("x1").asDouble();
                    detection.y1 = box.path("y1").asDouble();
                    detection.x2 = box.path("x2").asDouble();
                    detection.y2 = box.path("y2").asDouble();
                }
                
                // Add detection to list
                detections.add(detection);
            }
        } catch (Exception e) {
            // Wrap parsing errors
            throw new RuntimeException("Failed to parse Ultralytics response: " + e.getMessage(), e);
        }
        // Return parsed detections
        return detections;
    }

    // Cleanup method called on bean destruction
    @Override
    public void destroy() throws Exception {
        // Close connection manager
        if (connectionManager != null) {
            connectionManager.close();
        }
        // Close HTTP client
        if (httpClient != null) {
            httpClient.close();
        }
    }

    // Data class for detection results
    public static class Detection {
        // Detected object name
        public String name;
        // Confidence score (0-1)
        public double confidence;
        // Bounding box coordinates
        public double x1;
        public double y1;
        public double x2;
        public double y2;
    }
}
