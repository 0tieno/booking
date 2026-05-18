package com.kampuni.booking.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record RegistrationBeginRequest(
        @NotBlank @Email String email,
        String displayName
) {}

