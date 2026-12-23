package com.inventory.scheduler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Keeps the free-tier backend (Render) and database (Supabase) awake.
 *
 * - SELECT 1 counts as database activity, so Supabase doesn't pause the project.
 * - Render only counts incoming HTTP traffic, so the app also calls its own public
 *   URL (RENDER_EXTERNAL_URL is set by Render automatically). Locally it's unset
 *   and only the database query runs.
 *
 * This keeps a running instance awake; it can't wake one that is already asleep.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class KeepAliveScheduler {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final JdbcTemplate jdbcTemplate;

    @Value("${RENDER_EXTERNAL_URL:}")
    private String externalUrl;

    // Every 10 minutes, starting 1 minute after startup (Render sleeps after 15 idle minutes)
    @Scheduled(fixedRate = 10 * 60 * 1000, initialDelay = 60 * 1000)
    public void keepAlive() {
        try {
            jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            log.info("Keep-alive: database ping OK");
        } catch (Exception e) {
            log.warn("Keep-alive: database ping failed: {}", e.getMessage());
        }

        if (externalUrl == null || externalUrl.isBlank()) {
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(externalUrl + "/actuator/health"))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();
            HttpResponse<Void> response = HTTP.send(request, HttpResponse.BodyHandlers.discarding());
            log.info("Keep-alive: self ping returned {}", response.statusCode());
        } catch (Exception e) {
            log.warn("Keep-alive: self ping failed: {}", e.getMessage());
        }
    }
}
