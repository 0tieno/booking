package com.kampuni.booking.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record RegistrationFinishRequest(
        @NotBlank String sessionId,
        @NotNull WebAuthnRegistrationCredential credential,
        String deviceLabel   // optional friendly name, e.g. "iPhone 16 Face ID"
) {}
