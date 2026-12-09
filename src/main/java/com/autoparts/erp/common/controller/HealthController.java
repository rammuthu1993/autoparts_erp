package com.autoparts.erp.common.controller;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import java.util.Arrays;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private final JdbcTemplate jdbcTemplate;
    private final ObjectProvider<Flyway> flywayProvider;

    public HealthController(JdbcTemplate jdbcTemplate, ObjectProvider<Flyway> flywayProvider) {
        this.jdbcTemplate = jdbcTemplate;
        this.flywayProvider = flywayProvider;
    }

    @SecurityRequirements
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        try {
            Integer dbCheck = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            if (dbCheck == null || dbCheck != 1) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("status", "DOWN", "application", "autoparts-erp", "database", "DOWN", "flyway", "UNKNOWN"));
            }
        } catch (Exception ex) {
            log.warn("Readiness database check failed: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("status", "DOWN", "application", "autoparts-erp", "database", "DOWN", "flyway", "UNKNOWN"));
        }

        try {
            Flyway flyway = flywayProvider.getIfAvailable();
            if (flyway == null) {
                log.warn("Readiness Flyway check failed: Flyway bean is unavailable.");
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("status", "DOWN", "application", "autoparts-erp", "database", "UP", "flyway", "DOWN"));
            }

            MigrationInfoService info = flyway.info();
            MigrationInfo current = info.current();
            boolean hasFailed = Arrays.stream(info.all()).anyMatch(m -> m.getState().isFailed());
            boolean flywayOk = current != null && current.getVersion() != null && !hasFailed;
            if (!flywayOk) {
                log.warn("Readiness Flyway check failed: current={}, hasFailed={}",
                        current != null ? current.getVersion() : null,
                        hasFailed);
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("status", "DOWN", "application", "autoparts-erp", "database", "UP", "flyway", "DOWN"));
            }

            return ResponseEntity.ok(Map.of(
                    "status", "UP",
                    "application", "autoparts-erp",
                    "database", "UP",
                    "flyway", "UP"));
        } catch (Exception ex) {
            log.warn("Readiness Flyway check failed: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("status", "DOWN", "application", "autoparts-erp", "database", "UP", "flyway", "DOWN"));
        }
    }
}
