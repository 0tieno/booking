package com.kampuni.booking.dto.auth;

/**
 * Returned from begin steps — the sessionId ties the begin/finish pair together
 * and {@code publicKey} is the JSON options object for the browser's WebAuthn API.
 */
public record ChallengeResponse(String sessionId, String publicKey) {}

