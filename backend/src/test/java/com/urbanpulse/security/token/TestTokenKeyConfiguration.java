package com.urbanpulse.security.token;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import java.util.Optional;

/**
 * In the "test" profile the monolith signs with a key generated in memory, instead of reading
 * JWT_PRIVATE_KEY from the environment.
 */
@Configuration
@Profile("test")
public class TestTokenKeyConfiguration {

    @Bean
    @Primary
    public TokenSigningKeySource testTokenSigningKeySource() {
        return () -> Optional.of(TestTokenKeys.privateKey(TestTokenKeys.MONOLITH));
    }
}
