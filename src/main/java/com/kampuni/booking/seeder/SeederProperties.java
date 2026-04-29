package com.kampuni.booking.seeder;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Tunable knobs for {@link DataSeeder}, bound from the {@code app.seeder.*}
 * tree in {@code application.yml}. Every value has a sensible dev-friendly
 * default; the README's 1M/5M production targets are reached by overriding
 * the corresponding {@code APP_SEEDER_*} environment variables.
 */
@ConfigurationProperties(prefix = "app.seeder")
public record SeederProperties(
        boolean enabled,
        int users,
        int venues,
        int bookings,
        int payments,
        int waitlistEntries,
        int batchSize,
        int parallelism
) {
    public SeederProperties {
        if (batchSize <= 0)   batchSize   = 1_000;
        if (parallelism <= 0) parallelism = Runtime.getRuntime().availableProcessors();
    }
}

