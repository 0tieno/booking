package com.kampuni.booking.dto.auth;

/**
 * The browser's {@code PublicKeyCredential} serialized to JSON by the client
 * after calling {@code navigator.credentials.get()}.
 *
 * <p>All byte-array fields are Base64URL-encoded strings.
 */
public record WebAuthnAuthenticationCredential(
        String id,       // Base64URL credential ID
        String rawId,    // Base64URL
        String type,     // always "public-key"
        AssertionResponseData response
) {
    public record AssertionResponseData(
            String clientDataJSON,    // Base64URL
            String authenticatorData, // Base64URL
            String signature,         // Base64URL
            String userHandle         // Base64URL (nullable for non-discoverable)
    ) {}
}

