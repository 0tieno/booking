package com.kampuni.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.Instant;

/**
 * Stores a single WebAuthn/Passkey credential for a user.
 * Maps to the {@code user_passkeys} table in the schema.
 */
@Entity
@Table(
        name = "user_passkeys",
        indexes = {
                @Index(name = "idx_passkey_user_id", columnList = "user_id"),
                @Index(name = "idx_passkey_credential_id", columnList = "credential_id", unique = true)
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@SuperBuilder(toBuilder = true)
public class UserPasskey extends AbstractAuditableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /**
     * WebAuthn credential ID (raw bytes). Unique per credential.
     */
    @Column(name = "credential_id", nullable = false, unique = true, columnDefinition = "bytea")
    private byte[] credentialId;

    /**
     * COSE-encoded public key bytes.
     */
    @Column(name = "public_key_cose", nullable = false, columnDefinition = "bytea")
    private byte[] publicKeyCose;

    /**
     * Monotonically increasing signature counter. Used to detect cloned authenticators.
     */
    @Column(name = "sign_count", nullable = false)
    private long signCount;

    /**
     * User-friendly device label, e.g. "iPhone 16 Face ID".
     */
    @Column(name = "device_label", length = 120)
    private String deviceLabel;

    /**
     * Authenticator AAGUID — identifies the authenticator model (e.g. YubiKey 5).
     * Stored as UUID string; null when the authenticator reports AAGUID.ZERO.
     */
    @Column(name = "aaguid", length = 36)
    private String aaguid;

    /**
     * JSON-encoded list of authenticator transports, e.g. {@code ["internal","hybrid"]}.
     */
    @Column(name = "transports", columnDefinition = "text")
    private String transports;

    @Column(name = "backup_eligible", nullable = false)
    private boolean backupEligible;

    @Column(name = "backup_state", nullable = false)
    private boolean backupState;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    // ── mutators ──────────────────────────────────────────────────────────

    public void updateSignCount(long newCount) {
        this.signCount = newCount;
    }

    public void updateBackupState(boolean backupState) {
        this.backupState = backupState;
    }

    public void markUsed() {
        this.lastUsedAt = Instant.now();
    }

    public void revoke() {
        this.revokedAt = Instant.now();
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }
}

