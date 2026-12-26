package com.urbanpulse.security.token;

import java.security.interfaces.RSAPrivateCrtKey;
import java.util.Optional;

/**
 * Provides the private key that signs the access tokens. Empty when no key is configured: the
 * monolith still starts and works, it just cannot issue tokens (controlled degradation).
 */
public interface TokenSigningKeySource {

    Optional<RSAPrivateCrtKey> privateKey();
}
