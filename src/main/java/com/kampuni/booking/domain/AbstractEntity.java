package com.kampuni.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.UUID;

/**
 * Identity-only base class for every persisted entity.
 *
 * <p>Equality and hash are intentionally <strong>hand-written</strong>. Never use
 * Lombok's {@code @EqualsAndHashCode} on JPA entities — it walks every field and
 * triggers lazy-proxy initialization the moment the entity enters a {@code HashSet}
 * or is used as a {@code Map} key, a notorious N+1 source.
 *
 * <p>The id is auto-generated client-side via {@link UUID#randomUUID()} as a
 * {@code @Builder.Default}, so it is non-null the instant a builder produces an
 * instance and stays stable across detach/merge cycles.
 */
@MappedSuperclass
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder(toBuilder = true)
public abstract class AbstractEntity {

    @Id
    @Builder.Default
    @Column(nullable = false, updatable = false, columnDefinition = "uuid")
    private UUID id = UUID.randomUUID();

    @Override
    public final boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof AbstractEntity that)) return false;
        if (!this.getClass().equals(that.getClass())) return false;
        return id != null && id.equals(that.id);
    }

    @Override
    public final int hashCode() {
        // Class-keyed constant: stable, never null, never touches lazy fields.
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "{id=" + id + "}";
    }
}

