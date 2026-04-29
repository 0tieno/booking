package com.kampuni.booking.seeder;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Manual trigger for {@link DataSeeder}, mounted at {@code POST /internal/seed}.
 *
 * <p>Use this when {@code app.seeder.enabled=false} but you still want to
 * seed on demand (e.g. after a manual {@code TRUNCATE}). The seeder remains
 * idempotent — it will skip any table that already has rows.
 *
 * <p>This endpoint is intentionally <strong>unauthenticated</strong> for the
 * learning project. Before deploying anywhere reachable, gate it behind a
 * filter that checks for an internal IP / shared secret.
 */
@Slf4j
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class SeederController {

    private final DataSeeder seeder;

    @PostMapping("/seed")
    public ResponseEntity<Map<String, Object>> trigger() {
        long t0 = System.currentTimeMillis();
        log.info("Manual /internal/seed invoked");
        seeder.seed();
        long elapsed = System.currentTimeMillis() - t0;
        return ResponseEntity.ok(Map.of(
                "status", "ok",
                "elapsedMs", elapsed
        ));
    }
}

