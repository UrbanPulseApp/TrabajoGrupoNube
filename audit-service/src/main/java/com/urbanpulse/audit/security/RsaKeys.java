package com.urbanpulse.audit.security;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Reads the RSA keys of the access tokens from environment variables (ADR-17).
 *
 * <p>Accepted formats: the Base64 of the DER key on a single line (what
 * {@code scripts/generate-jwt-keys.sh} writes, and what fits in a {@code .env} file) or a PEM
 * block. Private keys are PKCS#8 ({@code BEGIN PRIVATE KEY}); public keys are X.509
 * ({@code BEGIN PUBLIC KEY}). Error messages never include the key itself.
 */
public final class RsaKeys {

    /** Minimum modulus size accepted for RS256 keys. */
    public static final int MIN_KEY_SIZE_BITS = 2048;

    private RsaKeys() {
    }

    /** Parses an RSA private key (PKCS#8). */
    public static RSAPrivateCrtKey parsePrivateKey(String encoded) {
        try {
            byte[] der = decode(encoded);
            RSAPrivateCrtKey key = (RSAPrivateCrtKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
            requireMinimumSize(key.getModulus());
            return key;
        } catch (GeneralSecurityException | IllegalArgumentException | ClassCastException ex) {
            throw new IllegalStateException("JWT_PRIVATE_KEY is not a valid RSA private key (PKCS#8, Base64 or PEM)", ex);
        }
    }

    /** Parses an RSA public key (X.509 SubjectPublicKeyInfo). */
    public static RSAPublicKey parsePublicKey(String encoded) {
        try {
            byte[] der = decode(encoded);
            RSAPublicKey key = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(der));
            requireMinimumSize(key.getModulus());
            return key;
        } catch (GeneralSecurityException | IllegalArgumentException | ClassCastException ex) {
            throw new IllegalStateException("JWT_PUBLIC_KEY is not a valid RSA public key (X.509, Base64 or PEM)", ex);
        }
    }

    /** Derives the public key from a private key, so the monolith only needs JWT_PRIVATE_KEY. */
    public static RSAPublicKey publicKeyOf(RSAPrivateCrtKey privateKey) {
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot derive the RSA public key", ex);
        }
    }

    private static byte[] decode(String encoded) {
        if (encoded == null || encoded.trim().isEmpty()) {
            throw new IllegalArgumentException("empty key");
        }
        String base64 = encoded
                .replaceAll("-----(BEGIN|END) [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }

    private static void requireMinimumSize(BigInteger modulus) {
        if (modulus.bitLength() < MIN_KEY_SIZE_BITS) {
            throw new IllegalArgumentException("RSA key shorter than " + MIN_KEY_SIZE_BITS + " bits");
        }
    }
}
