package com.kampuni.booking.controller;

import com.kampuni.booking.dto.auth.AuthResponse;
import com.kampuni.booking.dto.auth.AuthenticationBeginRequest;
import com.kampuni.booking.dto.auth.AuthenticationFinishRequest;
import com.kampuni.booking.dto.auth.ChallengeResponse;
import com.kampuni.booking.dto.auth.RegistrationBeginRequest;
import com.kampuni.booking.dto.auth.RegistrationFinishRequest;
import com.kampuni.booking.service.PasskeyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * Passkey-only authentication endpoints (webauthn4j backed).
 *
 * <h3>Registration flow</h3>
 * <pre>
 * POST /api/v1/auth/passkey/register/begin
 *   Body: { "email": "alice@example.com", "displayName": "Alice" }
 *   → { "sessionId": "...", "publicKey": "{...PublicKeyCredentialCreationOptions JSON...}" }
 *
 * // Browser:
 * const opts = JSON.parse(response.publicKey);
 * opts.challenge = base64urlToBuffer(opts.challenge);
 * opts.user.id   = base64urlToBuffer(opts.user.id);
 * const cred = await navigator.credentials.create({ publicKey: opts });
 *
 * POST /api/v1/auth/passkey/register/finish
 *   Body: { "sessionId": "...", "credential": { "id": "...", "rawId": "...",
 *           "type": "public-key", "response": { "clientDataJSON": "...",
 *           "attestationObject": "...", "transports": ["internal"] } },
 *           "deviceLabel": "iPhone 16" }
 *   → { "accessToken": "...", "userId": "...", "email": "...", "role": "..." }
 * </pre>
 *
 * <h3>Authentication flow</h3>
 * <pre>
 * POST /api/v1/auth/passkey/authenticate/begin
 *   Body: { "email": "alice@example.com" }  ← optional; omit for discoverable creds
 *   → { "sessionId": "...", "publicKey": "{...PublicKeyCredentialRequestOptions JSON...}" }
 *
 * POST /api/v1/auth/passkey/authenticate/finish
 *   Body: { "sessionId": "...", "credential": { "id": "...", "response": {
 *           "clientDataJSON": "...", "authenticatorData": "...",
 *           "signature": "...", "userHandle": "..." } } }
 *   → { "accessToken": "...", ... }
 * </pre>
 */
@RestController
@RequestMapping("/api/v1/auth/passkey")
@RequiredArgsConstructor
public class AuthController {

    private final PasskeyService passkeyService;

    // ── Registration ──────────────────────────────────────────────────────

    @PostMapping("/register/begin")
    public ResponseEntity<ChallengeResponse> registerBegin(
            @Valid @RequestBody RegistrationBeginRequest req) {

        PasskeyService.RegistrationBeginResult result =
                passkeyService.beginRegistration(req.email(), req.displayName());

        return ResponseEntity.ok(new ChallengeResponse(result.sessionId(), result.publicKeyOptions()));
    }

    @PostMapping("/register/finish")
    public ResponseEntity<AuthResponse> registerFinish(
            @Valid @RequestBody RegistrationFinishRequest req) {

        AuthResponse authResponse = passkeyService.finishRegistration(
                req.sessionId(), req.credential(), req.deviceLabel());

        return ResponseEntity.ok(authResponse);
    }

    // ── Authentication ────────────────────────────────────────────────────

    @PostMapping("/authenticate/begin")
    public ResponseEntity<ChallengeResponse> authenticateBegin(
            @RequestBody(required = false) AuthenticationBeginRequest req) {

        Optional<String> email = Optional.ofNullable(req).map(AuthenticationBeginRequest::email);
        PasskeyService.AssertionBeginResult result = passkeyService.beginAuthentication(email);

        return ResponseEntity.ok(new ChallengeResponse(result.sessionId(), result.publicKeyOptions()));
    }

    @PostMapping("/authenticate/finish")
    public ResponseEntity<AuthResponse> authenticateFinish(
            @Valid @RequestBody AuthenticationFinishRequest req) {

        AuthResponse authResponse = passkeyService.finishAuthentication(req.sessionId(), req.credential());
        return ResponseEntity.ok(authResponse);
    }
}
