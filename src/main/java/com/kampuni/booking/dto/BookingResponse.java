package com.kampuni.booking.dto;

import com.kampuni.booking.domain.Booking;
import com.kampuni.booking.domain.BookingPaymentStatus;
import com.kampuni.booking.domain.BookingStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbound payload returned by booking endpoints. Immutable by construction;
 * never expose JPA entities across the API boundary — they may carry uninitialized
 * lazy proxies that explode when the open-in-view filter is disabled (which it is).
 */
public record BookingResponse(
        UUID id,
        UUID userId,
        UUID venueId,
        Instant start,
        Instant end,
        BookingStatus status,
        BookingPaymentStatus paymentStatus,
        Instant createdAt
) {
    /** Builds a response from a managed {@link Booking}. Caller must ensure
     *  {@code user} and {@code venue} associations are already initialized
     *  (use a fetch join in the repository query). */
    public static BookingResponse from(Booking b) {
        return new BookingResponse(
                b.getId(),
                b.getUser().getId(),
                b.getVenue().getId(),
                b.getStartTime(),
                b.getEndTime(),
                b.getStatus(),
                b.getPaymentStatus(),
                b.getCreatedAt()
        );
    }
}

