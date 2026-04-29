package com.kampuni.booking.domain;

/**
 * Lifecycle of a {@link Booking}.
 *
 * <pre>
 *   PENDING ──► CONFIRMED ──► CANCELLED
 *      │                         ▲
 *      └─────────────────────────┘
 * </pre>
 */
public enum BookingStatus {
    PENDING,
    CONFIRMED,
    CANCELLED;

    public boolean canTransitionTo(BookingStatus next) {
        return switch (this) {
            case PENDING   -> next == CONFIRMED || next == CANCELLED;
            case CONFIRMED -> next == CANCELLED;
            case CANCELLED -> false;
        };
    }
}

