// Package declaration for the application
package com.example;

// Import Configuration annotation for Spring configuration classes
import org.springframework.context.annotation.Configuration;
// Import CacheControl for HTTP cache control settings
import org.springframework.http.CacheControl;
// Import ResourceHandlerRegistry for configuring static resource handlers
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
// Import WebMvcConfigurer interface for customizing Spring MVC configuration)
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// Mark this class as a Spring configuration class
@Configuration
// Web configuration class that implements Spring MVC configurator
public class WebConfig implements WebMvcConfigurer {

    // Override method to add custom resource handlers
    @Override
    // Configure static resource handlers for serving files
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Map all URL patterns to static resources
        registry.addResourceHandler("/**")
                // Serve resources from the classpath static directory
                .addResourceLocations("classpath:/static/")
                // Disable caching to ensure fresh content is always served
                .setCacheControl(CacheControl.noStore());
    }
}
