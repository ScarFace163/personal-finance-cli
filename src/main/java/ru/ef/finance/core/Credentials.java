package ru.ef.finance.core;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public record Credentials(String salt, String hash) {
    private static final SecureRandom RANDOM = new SecureRandom();

    public static Credentials create(char[] password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        return new Credentials(Base64.getEncoder().encodeToString(salt),
                Base64.getEncoder().encodeToString(derive(password, salt)));
    }

    public boolean matches(char[] password) {
        byte[] actual = derive(password, Base64.getDecoder().decode(salt));
        return MessageDigest.isEqual(Base64.getDecoder().decode(hash), actual);
    }

    private static byte[] derive(char[] password, byte[] salt) {
        var spec = new PBEKeySpec(password, salt, 210_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Не удалось обработать пароль.", e);
        } finally {
            spec.clearPassword();
        }
    }
}
