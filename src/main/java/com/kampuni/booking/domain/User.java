package com.kampuni.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.util.Objects;

/**
 * A registered platform user.
 *
 * <p>Two columns earn their place by feeding downstream DSA work:
 * <ul>
 *   <li>{@code fullName} — inserted into the autocomplete {@code Trie} (Phase 2).</li>
 *   <li>{@code loyaltyPoints} — primary key for the waitlist max-heap (Phase 4).</li>
 * </ul>
 */
@Entity
@Table(
        name = "users",
        indexes = {
                @Index(name = "idx_users_email",   columnList = "email",        unique = true),
                @Index(name = "idx_users_phone",   columnList = "phone_number", unique = true),
                @Index(name = "idx_users_loyalty", columnList = "loyalty_points"),
                @Index(name = "idx_users_role",    columnList = "role")
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@SuperBuilder(toBuilder = true)
public class User extends AbstractAuditableEntity {

    @NotBlank @Email @Size(max = 255)
    @Column(nullable = false, length = 255)
    private String email;

    @NotBlank @Size(max = 32)
    @Column(name = "phone_number", nullable = false, length = 32)
    private String phoneNumber;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private UserRole role = UserRole.USER;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private UserStatus status = UserStatus.ACTIVE;

    @NotBlank @Size(max = 255)
    @Column(name = "full_name", nullable = false, length = 255)
    private String fullName;

    @NotBlank @Size(max = 255)
    @Column(nullable = false, length = 255)
    private String location;

    @Min(0)
    @Column(nullable = false)
    private int age;

    @PositiveOrZero
    @Column(name = "loyalty_points", nullable = false)
    @Builder.Default
    private int loyaltyPoints = 0;

    // ───────────────────── behavior (not boilerplate) ─────────────────────

    /** Adjusts loyalty by a signed delta; never lets the balance go negative. */
    public void adjustLoyalty(int delta) {
        long next = (long) this.loyaltyPoints + delta;
        if (next < 0) {
            throw new IllegalStateException(
                    "loyalty_points cannot be negative (was=" + loyaltyPoints + ", delta=" + delta + ")");
        }
        this.loyaltyPoints = (int) next;
    }

    public void rename(String newFullName)   { this.fullName    = Objects.requireNonNull(newFullName); }
    public void relocate(String newLocation) { this.location    = Objects.requireNonNull(newLocation); }
    public void changeEmail(String newEmail) { this.email       = Objects.requireNonNull(newEmail); }
    public void changePhone(String newPhone) { this.phoneNumber = Objects.requireNonNull(newPhone); }
    public void promoteTo(UserRole newRole)  { this.role        = Objects.requireNonNull(newRole); }
    public void suspend()                    { this.status      = UserStatus.SUSPENDED; }
    public void activate()                   { this.status      = UserStatus.ACTIVE; }

    /** Explicit fallback getter for {@code status} in case Lombok skips it on Java 25. */
    public UserStatus getStatus() { return this.status; }
}

