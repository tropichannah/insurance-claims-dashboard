package com.hannahgaddie.claims;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the Insurance Claims Dashboard.
 *
 * <p>The app is a single Spring Boot service: it serves the dashboard
 * frontend from {@code src/main/resources/static} and exposes a JSON
 * REST API under {@code /api}. Data lives in an embedded H2 database
 * (MySQL-compatibility mode) that is created and seeded on startup,
 * so the whole project runs with one command and no setup.
 */
@SpringBootApplication
public class ClaimsDashboardApplication {

    public static void main(String[] args) {
        SpringApplication.run(ClaimsDashboardApplication.class, args);
    }
}
