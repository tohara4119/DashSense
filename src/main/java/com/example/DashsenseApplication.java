package com.example;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Main application class for the DashSense Spring Boot application.
 * <p>
 * This class serves as the entry point for the application and configures
 * Spring Boot's auto-configuration capabilities.
 * </p>
 */
@SpringBootApplication
public class DashsenseApplication {

    /**
     * Main entry point for the DashSense application.
     *
     * @param args command line arguments passed to the application
     */
    public static void main(String[] args) {
        SpringApplication.run(DashsenseApplication.class, args);
    }
}
