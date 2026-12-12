package com.jotter.app;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Account-vault crypto, byte-compatible with frontend/src/crypto/encryption.ts.
 *
 * The web client wraps a random 256-bit master key with a key derived from the
 * account password (PBKDF2-HMAC-SHA256) and encrypts note fields with that master
 * key using AES-256-GCM (12-byte IV, 128-bit tag, standard Base64). This class
 * does the same so notes synced from Android can be read by the web client and
 * are never sent to the server in plaintext.
 *
 * Plain JVM code (no Android APIs) so it can be tested off-device.
 */
public final class VaultCrypto {
    public static final String ALGORITHM_NAME = "AES-GCM";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private VaultCrypto() {}

    /** One encrypted field: Base64 ciphertext (with GCM tag appended) and Base64 IV. */
    public static final class Sealed {
        public final String ciphertext;
        public final String iv;

        public Sealed(String ciphertext, String iv) {
            this.ciphertext = ciphertext;
            this.iv = iv;
        }
    }

    /**
     * Unwraps the account master key, as stored by the web client in
     * {@code encrypted_master_key}. Throws if the password is wrong.
     */
    public static byte[] unwrapMasterKey(
            String password, String saltB64, String ivB64, String wrappedB64, int iterations)
            throws GeneralSecurityException {
        byte[] salt = Base64.getDecoder().decode(saltB64);
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
        byte[] wrapKey;
        try {
            wrapKey = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(wrapKey, "AES"),
                new GCMParameterSpec(TAG_BITS, Base64.getDecoder().decode(ivB64)));
        byte[] master = cipher.doFinal(Base64.getDecoder().decode(wrappedB64));
        if (master.length != KEY_BITS / 8) {
            throw new GeneralSecurityException("Unexpected master key length");
        }
        return master;
    }

    public static Sealed encrypt(byte[] masterKey, String plaintext) throws GeneralSecurityException {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(masterKey, "AES"), new GCMParameterSpec(TAG_BITS, iv));
        byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        return new Sealed(Base64.getEncoder().encodeToString(ct), Base64.getEncoder().encodeToString(iv));
    }

    public static String decrypt(byte[] masterKey, String ciphertextB64, String ivB64) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(masterKey, "AES"),
                new GCMParameterSpec(TAG_BITS, Base64.getDecoder().decode(ivB64)));
        return new String(cipher.doFinal(Base64.getDecoder().decode(ciphertextB64)), StandardCharsets.UTF_8);
    }
}
