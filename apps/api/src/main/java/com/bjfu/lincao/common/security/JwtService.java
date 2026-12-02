package com.bjfu.lincao.common.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 最小 JWT（HS256）实现：不引入第三方依赖，只做本项目需要的签发与校验。
 * 载荷：sub=账号ID、org=组织ID、path=组织路径、roles=角色码、iat/exp。
 */
@Component
public class JwtService {

    private static final Base64.Encoder B64U = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64U_DEC = Base64.getUrlDecoder();

    private final JwtProperties props;
    private final ObjectMapper mapper;

    public JwtService(JwtProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
        if (props.getSecret() == null || props.getSecret().length() < 16) {
            throw new IllegalStateException("lincao.jwt.secret 至少 16 个字符");
        }
    }

    public record Payload(String sub, long org, String path, List<String> roles, long iat, long exp, long ver) {
    }

    public String issue(String accountId, long orgId, String orgPath, List<String> roles, long version) {
        long now = Instant.now().getEpochSecond();
        Payload payload = new Payload(accountId, orgId, orgPath, roles, now, now + props.getTtlSeconds(), version);
        String head = B64U.encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String body;
        try {
            body = B64U.encodeToString(mapper.writeValueAsBytes(payload));
        } catch (Exception ex) {
            throw new IllegalStateException("JWT 载荷序列化失败", ex);
        }
        String signingInput = head + "." + body;
        return signingInput + "." + sign(signingInput);
    }

    /** 校验签名与过期时间；失败抛 {@link UnauthenticatedException}。 */
    public Payload verify(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthenticatedException("缺少令牌");
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new UnauthenticatedException("令牌格式不正确");
        }
        String expected = sign(parts[0] + "." + parts[1]);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                                   parts[2].getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthenticatedException("令牌签名无效");
        }
        Payload payload;
        try {
            payload = mapper.readValue(B64U_DEC.decode(parts[1]), Payload.class);
        } catch (Exception ex) {
            throw new UnauthenticatedException("令牌载荷无法解析");
        }
        if (payload.exp() < Instant.now().getEpochSecond()) {
            throw new UnauthenticatedException("令牌已过期");
        }
        return payload;
    }

    public long ttlSeconds() {
        return props.getTtlSeconds();
    }

    private String sign(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.getSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return B64U.encodeToString(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("JWT 签名失败", ex);
        }
    }

    @Component
    @ConfigurationProperties(prefix = "lincao.jwt")
    public static class JwtProperties {
        /** 签名密钥：必须用环境变量 LINCAO_JWT_SECRET 覆盖，默认值仅限本机开发。 */
        private String secret = "dev-only-secret-change-me-min-16";
        /** 有效期（秒），默认 8 小时。 */
        private long ttlSeconds = 28800;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getTtlSeconds() {
            return ttlSeconds;
        }

        public void setTtlSeconds(long ttlSeconds) {
            this.ttlSeconds = ttlSeconds;
        }
    }
}
