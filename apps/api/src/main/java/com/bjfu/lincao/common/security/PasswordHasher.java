package com.bjfu.lincao.common.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 口令哈希校验。格式：sha256$&lt;salt&gt;$&lt;hex&gt;，算法为 sha256(salt + password)。
 * 与 db/seed/V090__seed.sql 的种子哈希一致（口令 Passw0rd!）。
 */
public final class PasswordHasher {

    private PasswordHasher() {
    }

    public static boolean matches(String raw, String stored) {
        if (raw == null || stored == null) {
            return false;
        }
        String[] parts = stored.split("\\$", -1);
        if (parts.length != 3 || !"sha256".equals(parts[0])) {
            return false; // 非 sha256$salt$hex 格式一律拒绝
        }
        String salt = parts[1];
        String expected = parts[2];
        String actual = sha256Hex(salt + raw);
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expected.toLowerCase().getBytes(StandardCharsets.UTF_8));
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
