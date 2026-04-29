package com.kampuni.booking.dto;

import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.UUID;

/**
 * Inbound payload for {@code POST /bookings}.
 *
 * <p>Records are immutable by construction → inherently thread-safe under the
 * 10K+ virtual-thread load BookingOS targets. The {@code idempotencyKey} is
 * supplied by the client (typically as the {@code Idempotency-Key} HTTP header
 * mapped into the body) and is the contract that lets the server safely return
 * the cached response of a previous successful attempt.
 */
public record BookingRequest(
        @NotNull UUID idempotencyKey,
        @NotNull UUID userId,
        @NotNull UUID venueId,
        @NotNull Instant start,
        @NotNull Instant end
) {
    public BookingRequest {
        if (start != null && end != null && !end.isAfter(start)) {
            throw new IllegalArgumentException("end must be strictly after start");
        }
    }
}

