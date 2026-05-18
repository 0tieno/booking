package com.kampuni.booking.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AuthenticationFinishRequest(
        @NotBlank String sessionId,
        @NotNull WebAuthnAuthenticationCredential credential
) {}
