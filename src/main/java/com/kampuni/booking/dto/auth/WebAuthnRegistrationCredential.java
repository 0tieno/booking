package com.kampuni.booking.dto.auth;

import java.util.List;

/**
 * The browser's {@code PublicKeyCredential} serialized to JSON by the client
 * after calling {@code navigator.credentials.create()}.
 *
 * <p>All byte-array fields (clientDataJSON, attestationObject) are Base64URL-encoded
 * strings, matching the WebAuthn L3 JSON serialisation spec.
 */
public record WebAuthnRegistrationCredential(
        String id,          // Base64URL credential ID
        String rawId,       // Base64URL (same as id)
        String type,        // always "public-key"
        AttestationResponseData response
) {
    public record AttestationResponseData(
            String clientDataJSON,      // Base64URL
            String attestationObject,   // Base64URL
            List<String> transports     // e.g. ["internal","hybrid"]
    ) {}
}

