package com.kampuni.booking.domain;

/**
 * Lifecycle of a {@link WaitlistEntry}.
 *
 * <pre>
 *   WAITING ──► PROMOTED
 *       │
 *       └────► EXPIRED
 * </pre>
 */
public enum WaitlistStatus {
    WAITING,
    PROMOTED,
    EXPIRED
}

