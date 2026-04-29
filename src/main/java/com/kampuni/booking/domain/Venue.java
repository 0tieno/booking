package com.kampuni.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Objects;

/**
 * A bookable venue. {@code name} feeds the autocomplete Trie (Phase 2);
 * {@code capacity} caps concurrent confirmed bookings before the waitlist
 * heap takes over (Phase 4).
 *
 * <p>{@code location} is intentionally <strong>not</strong> indexed — the naive
 * {@code LinearSearchStrategy} must feel the pain of full-table scans during
 * JMH benchmarks against the in-memory Trie.
 */
@Entity
@Table(
        name = "venues",
        indexes = { @Index(name = "idx_venues_name", columnList = "name") }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@SuperBuilder(toBuilder = true)
public class Venue extends AbstractAuditableEntity {

    @NotBlank @Size(max = 255)
    @Column(nullable = false, length = 255)
    private String name;

    @Size(max = 500)
    @Column(length = 500)
    private String location;

    @Positive
    @Column(nullable = false)
    private int capacity;

    // ───────────────────── behavior ─────────────────────

    public void rename(String newName)       { this.name     = Objects.requireNonNull(newName); }
    public void relocate(String newLocation) { this.location = newLocation; }

    public void resize(int newCapacity) {
        if (newCapacity <= 0) throw new IllegalArgumentException("capacity must be positive");
        this.capacity = newCapacity;
    }
}

