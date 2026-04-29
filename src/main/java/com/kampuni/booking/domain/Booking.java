package com.kampuni.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A reservation of a {@link Venue} for a contiguous time interval.
 *
 * <p>The {@code [startTime, endTime)} pair is the keying interval for the
 * augmented Interval Tree built in Phase 3; {@code idempotencyKey} guards
 * {@code POST /bookings} against retry storms.
 *
 * <p>Associations are {@code LAZY} on purpose. At 5M rows we never want a
 * cascade-eager join to materialize a graph by accident.
 */
@Entity
@Table(
        name = "bookings",
        indexes = {
                @Index(name = "idx_bookings_venue_window", columnList = "venue_id, start_time, end_time"),
                @Index(name = "idx_bookings_user",         columnList = "user_id"),
                @Index(name = "idx_bookings_idem",         columnList = "idempotency_key", unique = true)
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@SuperBuilder(toBuilder = true)
public class Booking extends AbstractAuditableEntity {

    @NotNull
    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, columnDefinition = "uuid")
    private UUID idempotencyKey;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_bookings_user"))
    private User user;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_bookings_venue"))
    private Venue venue;

    @NotNull
    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @NotNull
    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private BookingStatus status = BookingStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", length = 16)
    @Builder.Default
    private BookingPaymentStatus paymentStatus = BookingPaymentStatus.PENDING;

    // ───────────────────── invariants ─────────────────────

    @PrePersist
    @PreUpdate
    private void enforceWindow() {
        if (endTime == null || startTime == null || !endTime.isAfter(startTime)) {
            throw new IllegalStateException("Booking endTime must be strictly after startTime");
        }
    }

    // ───────────────────── behavior ─────────────────────

    /** Returns the closed-open interval duration in seconds. */
    public long durationSeconds() {
        return endTime.getEpochSecond() - startTime.getEpochSecond();
    }

    /** True if the supplied window strictly overlaps this booking's window. */
    public boolean overlaps(Instant otherStart, Instant otherEnd) {
        return otherStart.isBefore(endTime) && otherEnd.isAfter(startTime);
    }

    /** Enforces the {@link BookingStatus} state machine. */
    public void transitionTo(BookingStatus next) {
        Objects.requireNonNull(next, "next");
        if (!this.status.canTransitionTo(next)) {
            throw new IllegalStateException("Illegal status transition " + this.status + " → " + next);
        }
        this.status = next;
    }

    public void markPayment(BookingPaymentStatus next) {
        this.paymentStatus = Objects.requireNonNull(next, "paymentStatus");
    }
}

