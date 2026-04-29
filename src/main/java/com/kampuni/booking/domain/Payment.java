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
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A money movement linked to a {@link Booking}.
 *
 * <p>{@code transactionRef} is the gateway-side identifier (e.g. M-Pesa code) and
 * is the unique correlation key for webhook reconciliation — never reuse it.
 *
 * <p>{@code amount} is stored as {@code DECIMAL(19,4)} (NUMERIC in PostgreSQL).
 * Money is <strong>never</strong> a {@code double}: floating-point rounding will
 * silently corrupt totals at scale.
 */
@Entity
@Table(
        name = "payments",
        indexes = {
                @Index(name = "idx_payments_user",    columnList = "user_id"),
                @Index(name = "idx_payments_booking", columnList = "booking_id"),
                @Index(name = "idx_payments_status",  columnList = "status"),
                @Index(name = "idx_payments_tx_ref",  columnList = "transaction_ref", unique = true)
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@SuperBuilder(toBuilder = true)
public class Payment extends AbstractAuditableEntity {

    private static final String DEFAULT_CURRENCY = "KES";

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_payments_user"))
    private User user;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_payments_booking"))
    private Booking booking;

    @NotNull @Positive
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @NotBlank @Size(min = 3, max = 3)
    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = DEFAULT_CURRENCY;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private PaymentStatus status = PaymentStatus.PENDING;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 16)
    private PaymentMethod paymentMethod;

    @NotBlank @Size(max = 128)
    @Column(name = "transaction_ref", nullable = false, unique = true, updatable = false, length = 128)
    private String transactionRef;

    // ───────────────────── behavior ─────────────────────

    /** Records the gateway's terminal verdict. {@code SUCCESS}/{@code FAILED} are terminal. */
    public void settle(PaymentStatus terminal) {
        Objects.requireNonNull(terminal, "status");
        if (this.status != PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment already settled: " + this.status);
        }
        if (terminal == PaymentStatus.PENDING) {
            throw new IllegalArgumentException("settle() requires a terminal status");
        }
        this.status = terminal;
    }
}

