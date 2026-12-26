package com.urbanpulse.security.token;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.interfaces.RSAPrivateCrtKey;
import java.util.Optional;

/**
 * Reads the signing key from {@code JWT_PRIVATE_KEY} (property
 * {@code urbanpulse.security.tokens.private-key}). The key never lives in the repository.
 *
 * <p>A malformed key stops the application at startup, so a configuration error is noticed
 * immediately instead of on the first token request. A missing key is allowed.
 */
@Component
public class EnvironmentTokenSigningKeySource implements TokenSigningKeySource {

    private static final Logger log = LoggerFactory.getLogger(EnvironmentTokenSigningKeySource.class);

    private final RSAPrivateCrtKey privateKey;

    public EnvironmentTokenSigningKeySource(
            @Value("${urbanpulse.security.tokens.private-key:}") String encodedPrivateKey) {
        if (encodedPrivateKey == null || encodedPrivateKey.trim().isEmpty()) {
            this.privateKey = null;
            log.warn("JWT_PRIVATE_KEY is not set: the monolith cannot issue access tokens for the microservices.");
        } else {
            this.privateKey = RsaKeys.parsePrivateKey(encodedPrivateKey);
        }
    }

    @Override
    public Optional<RSAPrivateCrtKey> privateKey() {
        return Optional.ofNullable(privateKey);
    }
}
