// Package declaration for the application
package com.example;

// Import Spring Boot's SpringApplication class for bootstrapping the application
import org.springframework.boot.SpringApplication;
// Import SpringBootApplication annotation for auto-configuration
import org.springframework.boot.autoconfigure.SpringBootApplication;

// Mark this class as the main Spring Boot application configuration
@SpringBootApplication
// Main application class
public class DashsenseApplication {
    // Entry point for the Java application
    public static void main(String[] args) {
        // Bootstrap the Spring Boot application with the given configuration class and arguments
        SpringApplication.run(DashsenseApplication.class, args);
    }
}
