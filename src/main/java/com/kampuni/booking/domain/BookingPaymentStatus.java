package com.kampuni.booking.domain;

/**
 * Payment view denormalized onto a {@link Booking}.
 *
 * <p>This is intentionally distinct from {@link PaymentStatus} on the
 * {@link Payment} entity: the booking-side enum reflects what the booking
 * <em>knows</em> about its payment, which lags behind external gateway state
 * by at most one webhook hop. Keeping them separate prevents accidental
 * coupling between gateway terminology and domain terminology.
 */
public enum BookingPaymentStatus {
    PENDING,
    PAID,
    FAILED
}

