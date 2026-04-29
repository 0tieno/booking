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
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.Objects;

/**
 * A user's request to be promoted to a {@link Booking} once a slot frees up at a
 * given {@link Venue}.
 *
 * <p>The triple {@code (loyaltySnapshot DESC, joinedAt ASC)} is the composite
 * comparator for the Phase 4 max-heap. {@code loyaltySnapshot} is frozen at
 * join time so that ongoing loyalty mutations on {@link User} do not violate
 * the heap invariant after insertion — use {@link #join} rather than the
 * raw builder when accepting a new entry from end users.
 */
@Entity
@Table(
        name = "waitlist_entries",
        indexes = {
                @Index(name = "idx_wl_venue_status", columnList = "venue_id, status"),
                @Index(name = "idx_wl_priority",     columnList = "venue_id, loyalty_snapshot, joined_at")
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@SuperBuilder(toBuilder = true)
public class WaitlistEntry extends AbstractEntity {

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_wl_user"))
    private User user;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_wl_venue"))
    private Venue venue;

    @PositiveOrZero
    @Column(name = "loyalty_snapshot", nullable = false, updatable = false)
    private int loyaltySnapshot;

    @NotNull
    @Column(name = "requested_start", nullable = false, updatable = false)
    private Instant requestedStart;

    @NotNull
    @Column(name = "requested_end", nullable = false, updatable = false)
    private Instant requestedEnd;

    @CreationTimestamp
    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private WaitlistStatus status = WaitlistStatus.WAITING;

    // ───────────────────── factory (snapshots loyalty) ─────────────────────

    public static WaitlistEntry join(User user, Venue venue, Instant requestedStart, Instant requestedEnd) {
        Objects.requireNonNull(user,           "user");
        Objects.requireNonNull(venue,          "venue");
        Objects.requireNonNull(requestedStart, "requestedStart");
        Objects.requireNonNull(requestedEnd,   "requestedEnd");
        if (!requestedEnd.isAfter(requestedStart)) {
            throw new IllegalArgumentException("requestedEnd must be strictly after requestedStart");
        }
        return WaitlistEntry.builder()
                .user(user)
                .venue(venue)
                .loyaltySnapshot(user.getLoyaltyPoints())
                .requestedStart(requestedStart)
                .requestedEnd(requestedEnd)
                .status(WaitlistStatus.WAITING)
                .build();
    }

    // ───────────────────── behavior ─────────────────────

    public void promote() {
        requireWaiting();
        this.status = WaitlistStatus.PROMOTED;
    }

    public void expire() {
        requireWaiting();
        this.status = WaitlistStatus.EXPIRED;
    }

    private void requireWaiting() {
        if (this.status != WaitlistStatus.WAITING) {
            throw new IllegalStateException("Waitlist entry already terminal: " + this.status);
        }
    }
}

