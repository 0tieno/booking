package com.kampuni.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Inbound query for {@code GET /search?q=&limit=}.
 *
 * <p>Both {@code LinearSearchStrategy} (naive) and {@code TrieSearchStrategy}
 * (optimized) consume this record in Phase 2 — same input, swappable algorithm.
 */
public record SearchRequest(
        @NotBlank @Size(min = 1, max = 100) String query,
        int limit
) {
    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT     = 100;

    public SearchRequest {
        // Compact constructor: defensive defaults & clamp.
        if (limit <= 0)        limit = DEFAULT_LIMIT;
        if (limit > MAX_LIMIT) limit = MAX_LIMIT;
    }

    public static SearchRequest of(String query) {
        return new SearchRequest(query, DEFAULT_LIMIT);
    }
}

