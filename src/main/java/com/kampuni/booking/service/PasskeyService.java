package com.kampuni.booking.service;

import com.kampuni.booking.domain.User;
import com.kampuni.booking.domain.UserPasskey;
import com.kampuni.booking.domain.UserRole;
import com.kampuni.booking.dto.auth.AuthResponse;
import com.kampuni.booking.dto.auth.WebAuthnAuthenticationCredential;
import com.kampuni.booking.dto.auth.WebAuthnRegistrationCredential;
import com.kampuni.booking.repository.UserPasskeyRepository;
import com.kampuni.booking.repository.UserRepository;
import com.kampuni.booking.security.JwtService;
import com.webauthn4j.WebAuthnAuthenticationManager;
import com.webauthn4j.WebAuthnRegistrationManager;
import com.webauthn4j.authenticator.AuthenticatorImpl;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.AuthenticationRequest;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.RegistrationRequest;
import com.webauthn4j.data.attestation.authenticator.AAGUID;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.authenticator.COSEKey;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import com.webauthn4j.util.Base64UrlUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Orchestrates WebAuthn / Passkey registration and authentication ceremonies
 * using the <a href="https://webauthn4j.github.io/webauthn4j/en/">webauthn4j</a> library
 * (split-manager pattern introduced in 0.22.x).
 *
 * <h3>Registration ceremony</h3>
 * <ol>
 *   <li>{@link #beginRegistration} — generates a cryptographic challenge and returns
 *       {@code PublicKeyCredentialCreationOptions} JSON for the browser.</li>
 *   <li>{@link #finishRegistration} — verifies the attestation, persists the credential.</li>
 * </ol>
 *
 * <h3>Authentication ceremony</h3>
 * <ol>
 *   <li>{@link #beginAuthentication} — generates a challenge and returns
 *       {@code PublicKeyCredentialRequestOptions} JSON for the browser.</li>
 *   <li>{@link #finishAuthentication} — verifies the assertion, issues a JWT.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@SuppressWarnings("deprecation") // RegistrationParameters / AuthenticationParameters are deprecated
                                  // in webauthn4j 0.22.x but still required by the validate() API
public class PasskeyService {

    private final WebAuthnRegistrationManager registrationManager;
    private final WebAuthnAuthenticationManager authenticationManager;
    private final ObjectConverter objectConverter;
    private final UserRepository userRepository;
    private final UserPasskeyRepository passkeyRepository;
    private final JwtService jwtService;

    @Value("${app.webauthn.rp-id:localhost}")
    private String rpId;

    @Value("${app.webauthn.rp-name:BookingOS}")
    private String rpName;

    @Value("${app.webauthn.origins:http://localhost:8080}")
    private String originsRaw;

    private final SecureRandom secureRandom = new SecureRandom();

    // In-memory ceremony sessions — keyed by a random session ID
    private final ConcurrentHashMap<String, RegistrationSession> registrationSessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AssertionSession> assertionSessions = new ConcurrentHashMap<>();

    // ── Registration ──────────────────────────────────────────────────────

    /**
     * Step 1 of registration.
     * Creates or reuses a user record, generates a WebAuthn challenge, and
     * returns {@code PublicKeyCredentialCreationOptions} JSON per the WebAuthn spec.
     */
    @Transactional
    public RegistrationBeginResult beginRegistration(String email, String displayName) {
        User user = findOrCreateUser(email, displayName);

        // Random 32-byte challenge (WebAuthn spec §7.1 step 1)
        byte[] challengeBytes = new byte[32];
        secureRandom.nextBytes(challengeBytes);

        String challengeB64 = b64url(challengeBytes);
        String userHandleB64 = b64url(user.getId().toString().getBytes(StandardCharsets.UTF_8));

        // Build PublicKeyCredentialCreationOptions (WebAuthn spec §5.4)
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("challenge", challengeB64);
        options.put("rp", Map.of("id", rpId, "name", rpName));
        options.put("user", Map.of(
                "id", userHandleB64,
                "name", email,
                "displayName", displayName != null ? displayName : email));
        options.put("pubKeyCredParams", List.of(
                Map.of("type", "public-key", "alg", COSEAlgorithmIdentifier.ES256.getValue()),
                Map.of("type", "public-key", "alg", COSEAlgorithmIdentifier.RS256.getValue())));
        options.put("authenticatorSelection", Map.of(
                "residentKey", "required",
                "requireResidentKey", true,
                "userVerification", "required"));
        options.put("timeout", 120_000);
        options.put("attestation", "none");

        String optionsJson = toJson(options);
        String sessionId = UUID.randomUUID().toString();
        registrationSessions.put(sessionId, new RegistrationSession(challengeBytes, email, Instant.now()));

        log.debug("Registration begin for {}, sessionId={}", email, sessionId);
        return new RegistrationBeginResult(sessionId, optionsJson);
    }

    /**
     * Step 2 of registration.
     * Verifies the attestation using webauthn4j, then persists the new {@link UserPasskey}.
     */
    @Transactional
    public AuthResponse finishRegistration(
            String sessionId,
            WebAuthnRegistrationCredential credential,
            String deviceLabel) {

        RegistrationSession session = registrationSessions.remove(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("Unknown or expired registration session: " + sessionId);
        }

        // Decode Base64URL client payload
        byte[] clientDataJSON    = Base64UrlUtil.decode(credential.response().clientDataJSON());
        byte[] attestationObject = Base64UrlUtil.decode(credential.response().attestationObject());

        // RegistrationRequest wraps the raw bytes from the authenticator
        RegistrationRequest registrationRequest = new RegistrationRequest(
                clientDataJSON,
                attestationObject);

        RegistrationParameters parameters = new RegistrationParameters(
                buildServerProperty(session.challenge()),
                true,   // userVerificationRequired (resident key enforces UV)
                true    // userPresenceRequired
        );

        // Core webauthn4j verification — parse then validate (§7.1 registration ceremony)
        RegistrationData registrationData = registrationManager.validate(registrationRequest, parameters);

        // Extract attested credential data from authenticator data
        AttestedCredentialData attestedCredData =
                registrationData.getAttestationObject().getAuthenticatorData().getAttestedCredentialData();

        byte[] credentialId   = attestedCredData.getCredentialId();
        byte[] publicKeyCose  = objectConverter.getCborConverter()
                .writeValueAsBytes(attestedCredData.getCOSEKey());
        long   signCount      = registrationData.getAttestationObject()
                .getAuthenticatorData().getSignCount();

        AAGUID aaguid    = attestedCredData.getAaguid();
        String aaguidStr = (aaguid == null || AAGUID.ZERO.equals(aaguid))
                ? null : aaguid.getValue().toString();

        var authData = registrationData.getAttestationObject().getAuthenticatorData();

        String transports = credential.response().transports() != null
                ? String.join(",", credential.response().transports()) : "";

        User user = userRepository.findByEmail(session.userEmail())
                .orElseThrow(() -> new IllegalStateException("User vanished during registration"));

        UserPasskey passkey = UserPasskey.builder()
                .user(user)
                .credentialId(credentialId)
                .publicKeyCose(publicKeyCose)
                .signCount(signCount)
                .deviceLabel(deviceLabel)
                .transports(transports)
                .aaguid(aaguidStr)
                .backupEligible(authData.isFlagBE())
                .backupState(authData.isFlagBS())
                .build();

        passkeyRepository.save(passkey);
        log.info("Registered passkey for {} — credId={}", session.userEmail(),
                b64url(credentialId));

        return issueToken(user);
    }

    // ── Authentication ────────────────────────────────────────────────────

    /**
     * Step 1 of authentication.
     * Returns {@code PublicKeyCredentialRequestOptions} JSON per the WebAuthn spec.
     *
     * @param email optional: include to restrict to a specific user's credentials
     *              (targeted / non-discoverable flow). Omit for discoverable-credential flow.
     */
    public AssertionBeginResult beginAuthentication(Optional<String> email) {
        byte[] challengeBytes = new byte[32];
        secureRandom.nextBytes(challengeBytes);
        String challengeB64 = b64url(challengeBytes);

        // allowCredentials — empty list means "any resident credential" (discoverable)
        List<Map<String, Object>> allowCredentials = new ArrayList<>();
        email.ifPresent(e ->
                passkeyRepository.findActiveByUserEmail(e).forEach(p -> {
                    Map<String, Object> descriptor = new LinkedHashMap<>();
                    descriptor.put("type", "public-key");
                    descriptor.put("id", b64url(p.getCredentialId()));
                    allowCredentials.add(descriptor);
                }));

        // Build PublicKeyCredentialRequestOptions (WebAuthn spec §5.5)
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("challenge", challengeB64);
        options.put("timeout", 120_000);
        options.put("rpId", rpId);
        options.put("allowCredentials", allowCredentials);
        options.put("userVerification", "required");

        String optionsJson = toJson(options);
        String sessionId = UUID.randomUUID().toString();
        assertionSessions.put(sessionId, new AssertionSession(challengeBytes, Instant.now()));

        return new AssertionBeginResult(sessionId, optionsJson);
    }

    /**
     * Step 2 of authentication.
     * Verifies the assertion using webauthn4j, updates the sign counter, issues a JWT.
     */
    @Transactional
    public AuthResponse finishAuthentication(String sessionId, WebAuthnAuthenticationCredential credential) {
        AssertionSession session = assertionSessions.remove(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("Unknown or expired authentication session: " + sessionId);
        }

        byte[] credentialId      = Base64UrlUtil.decode(credential.id());
        byte[] clientDataJSON    = Base64UrlUtil.decode(credential.response().clientDataJSON());
        byte[] authenticatorData = Base64UrlUtil.decode(credential.response().authenticatorData());
        byte[] signature         = Base64UrlUtil.decode(credential.response().signature());
        byte[] userHandle        = credential.response().userHandle() != null
                ? Base64UrlUtil.decode(credential.response().userHandle()) : null;

        // Lookup stored credential
        UserPasskey passkey = passkeyRepository.findByCredentialId(credentialId)
                .filter(p -> !p.isRevoked())
                .orElseThrow(() -> new IllegalArgumentException("Credential not found or revoked"));

        // Reconstruct the Authenticator from stored data (webauthn4j §7.2 step 6)
        COSEKey coseKey = objectConverter.getCborConverter()
                .readValue(passkey.getPublicKeyCose(), COSEKey.class);

        AAGUID aaguid = (passkey.getAaguid() != null)
                ? new AAGUID(UUID.fromString(passkey.getAaguid()))
                : AAGUID.ZERO;

        AttestedCredentialData attestedCredData =
                new AttestedCredentialData(aaguid, credentialId, coseKey);

        AuthenticatorImpl authenticator = new AuthenticatorImpl(
                attestedCredData,
                null,                   // no attestation statement stored
                passkey.getSignCount()
        );

        AuthenticationRequest authRequest = new AuthenticationRequest(
                credentialId,
                userHandle,
                clientDataJSON,
                authenticatorData,
                signature);

        AuthenticationParameters authParams = new AuthenticationParameters(
                buildServerProperty(session.challenge()),
                authenticator,
                true,   // userVerificationRequired
                true    // userPresenceRequired
        );

        // Core webauthn4j verification — parse then validate (§7.2 authentication ceremony)
        AuthenticationData authData = authenticationManager.validate(authRequest, authParams);

        // Update monotonic counter (§7.2 step 17) and usage metadata
        passkey.updateSignCount(authData.getAuthenticatorData().getSignCount());
        passkey.updateBackupState(authData.getAuthenticatorData().isFlagBS());
        passkey.markUsed();

        User user = passkey.getUser();
        log.info("Passkey authentication successful for {}", user.getEmail());
        return issueToken(user);
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private ServerProperty buildServerProperty(byte[] challenge) {
        Set<Origin> origins = Arrays.stream(originsRaw.split(","))
                .map(String::trim)
                .map(Origin::new)
                .collect(Collectors.toSet());
        return new ServerProperty(origins, rpId, new DefaultChallenge(challenge), null);
    }

    private AuthResponse issueToken(User user) {
        String token = jwtService.generateToken(
                user.getEmail(), user.getId().toString(), user.getRole().name());
        return new AuthResponse(token, user.getId().toString(), user.getEmail(), user.getRole().name());
    }

    @Transactional
    User findOrCreateUser(String email, String displayName) {
        return userRepository.findByEmail(email).orElseGet(() ->
                userRepository.save(User.builder()
                        .email(email)
                        .fullName(displayName != null ? displayName : email)
                        .phoneNumber("")
                        .location("")
                        .age(0)
                        .role(UserRole.USER)
                        .build()));
    }

    private static String b64url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String toJson(Object obj) {
        return objectConverter.getJsonConverter().writeValueAsString(obj);
    }

    // ── Session cleanup ───────────────────────────────────────────────────

    @Scheduled(fixedDelay = 300_000)
    public void cleanupStaleSessions() {
        Instant cutoff = Instant.now().minusSeconds(300);
        registrationSessions.entrySet().removeIf(e -> e.getValue().createdAt().isBefore(cutoff));
        assertionSessions.entrySet().removeIf(e -> e.getValue().createdAt().isBefore(cutoff));
    }

    // ── Public result types ───────────────────────────────────────────────

    public record RegistrationBeginResult(String sessionId, String publicKeyOptions) {}

    public record AssertionBeginResult(String sessionId, String publicKeyOptions) {}

    // ── Private session records ───────────────────────────────────────────

    private record RegistrationSession(byte[] challenge, String userEmail, Instant createdAt) {}

    private record AssertionSession(byte[] challenge, Instant createdAt) {}
}

