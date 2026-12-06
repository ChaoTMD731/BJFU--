package com.bjfu.lincao.common.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * 新口令使用 PBKDF2，兼容种子账号的 sha256$&lt;salt&gt;$&lt;hex&gt;。
 */
public final class PasswordHasher {
    private static final String PBKDF2_FORMAT = "pbkdf2-sha256";
    private static final int ITERATIONS = 600_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordHasher() {
    }

    public static String hash(String raw) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var encoder = Base64.getUrlEncoder().withoutPadding();
        return PBKDF2_FORMAT + "$" + ITERATIONS + "$" + encoder.encodeToString(salt)
                + "$" + encoder.encodeToString(pbkdf2(raw, salt, ITERATIONS));
    }

    public static boolean matches(String raw, String stored) {
        if (raw == null || stored == null) {
            return false;
        }
        String[] parts = stored.split("\\$", -1);
        if (parts.length == 4 && PBKDF2_FORMAT.equals(parts[0])) {
            try {
                int iterations = Integer.parseInt(parts[1]);
                var decoder = Base64.getUrlDecoder();
                byte[] salt = decoder.decode(parts[2]);
                byte[] expected = decoder.decode(parts[3]);
                return iterations >= 100_000 && iterations <= 2_000_000 && salt.length == 16
                        && expected.length == 32 && MessageDigest.isEqual(pbkdf2(raw, salt, iterations), expected);
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        if (parts.length != 3 || !"sha256".equals(parts[0])) {
            return false; // 非 sha256$salt$hex 格式一律拒绝
        }
        String salt = parts[1];
        String expected = parts[2];
        String actual = sha256Hex(salt + raw);
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expected.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] pbkdf2(String raw, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(raw.toCharArray(), salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("PBKDF2 unavailable", ex);
        } finally {
            spec.clearPassword();
        }
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
