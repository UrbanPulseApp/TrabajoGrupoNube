package com.urbanpulse.audit.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.urbanpulse.audit.security.RsaKeys;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/**
 * RSA key pairs generated in memory for the tests, so no private key is ever committed to the
 * repository (not even a test one).
 */
public final class TestTokenKeys {

    /** Plays the role of the monolith's signing key: the service under test receives its public half. */
    public static final KeyPair MONOLITH = generate();

    private TestTokenKeys() {
    }

    public static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(RsaKeys.MIN_KEY_SIZE_BITS);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Value that a microservice would receive in JWT_PUBLIC_KEY. */
    public static String publicKeyBase64(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
    }

    /** Value that the monolith would receive in JWT_PRIVATE_KEY. */
    public static String privateKeyBase64(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
    }

    public static RSAPrivateCrtKey privateKey(KeyPair keyPair) {
        return (RSAPrivateCrtKey) keyPair.getPrivate();
    }

    /** Signs arbitrary claims, to build tokens the monolith would never issue (wrong issuer, bad role...). */
    public static String sign(KeyPair keyPair, JwtClaimsSet claims) {
        try {
            RSAKey jwk = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                    .privateKey(keyPair.getPrivate())
                    .keyIDFromThumbprint()
                    .build();
            JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(jwk.getKeyID()).build();
            return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)))
                    .encode(JwtEncoderParameters.from(header, claims))
                    .getTokenValue();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
