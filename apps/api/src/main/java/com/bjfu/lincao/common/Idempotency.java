package com.bjfu.lincao.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 幂等作用域与请求内容哈希（需求 §5）。
 *
 * 作用域字符串 = 账号ID | 动作 | 业务对象ID | 客户端 Key，
 * 存进各表的 idempotency_key 列（SHA-256 十六进制，64 字符），
 * 从而天然按「账号 + 动作 + 对象」隔离；同 Key 不同内容用 request_hash 判定。
 */
public final class Idempotency {

    private Idempotency() {
    }

    public static String scope(long accountId, String action, String objectId, String clientKey) {
        return sha256(accountId + "|" + action + "|" + objectId + "|" + clientKey);
    }

    public static String content(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            sb.append(part == null ? "" : part).append('|');
        }
        return sha256(sb.toString());
    }

    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }
}
