package com.kampuni.booking.security;

import com.webauthn4j.WebAuthnAuthenticationManager;
import com.webauthn4j.WebAuthnRegistrationManager;
import com.webauthn4j.converter.util.ObjectConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * webauthn4j configuration following the 0.22.x split-manager pattern documented at
 * <a href="https://webauthn4j.github.io/webauthn4j/en/">webauthn4j docs</a>.
 *
 * <p>Two specialised managers are preferred over the legacy {@code WebAuthnManager}:
 * <ul>
 *   <li>{@link WebAuthnRegistrationManager} — handles the registration ceremony (§7.1)</li>
 *   <li>{@link WebAuthnAuthenticationManager} — handles the authentication ceremony (§7.2)</li>
 * </ul>
 *
 * <p>{@code createNonStrictWebAuthnRegistrationManager()} skips attestation trust-store
 * validation, which is appropriate for most consumer applications.  Switch to the
 * full constructor + a custom {@code CertPathTrustworthinessValidator} to enforce
 * hardware attestation (e.g. FIDO MDS3).
 */
@Configuration
public class WebAuthnConfig {

    /**
     * Shared converter — bundles pre-configured Jackson JSON + CBOR mappers with all
     * webauthn4j serializers/deserializers (COSE keys, attestation formats, etc.).
     */
    @Bean
    public ObjectConverter objectConverter() {
        return new ObjectConverter();
    }

    @Bean
    public WebAuthnRegistrationManager webAuthnRegistrationManager(ObjectConverter objectConverter) {
        return WebAuthnRegistrationManager
                .createNonStrictWebAuthnRegistrationManager(objectConverter);
    }

    @Bean
    public WebAuthnAuthenticationManager webAuthnAuthenticationManager(ObjectConverter objectConverter) {
        // Empty custom-validator list — extend to add custom post-validation logic
        return new WebAuthnAuthenticationManager(List.of(), objectConverter);
    }
}
