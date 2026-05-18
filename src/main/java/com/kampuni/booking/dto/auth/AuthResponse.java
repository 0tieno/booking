package com.kampuni.booking.dto.auth;

/**
 * Returned after a successful registration or authentication ceremony.
 */
public record AuthResponse(
        String accessToken,
        String userId,
        String email,
        String role
) {}

