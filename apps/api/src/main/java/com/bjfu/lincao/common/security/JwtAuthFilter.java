package com.bjfu.lincao.common.security;

import java.io.IOException;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 解析 Bearer 令牌并写入 {@link UserContext}；对需要登录的路径做前置拦截。
 * 免登录：登录和注册联系信息、/actuator/**、静态资源。
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final ObjectMapper mapper;

    private final com.bjfu.lincao.platform.service.AccountManagement accounts;

    public JwtAuthFilter(JwtService jwtService, ObjectMapper mapper,
                         com.bjfu.lincao.platform.service.AccountManagement accounts) {
        this.accounts = accounts;
        this.jwtService = jwtService;
        this.mapper = mapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        List<String> publicPrefixes = List.of("/api/v1/auth/login", "/actuator", "/error");
        boolean publicRequest = publicPrefixes.stream().anyMatch(path::startsWith)
                || ("GET".equals(request.getMethod()) && "/api/v1/auth/registration-contact".equals(path));

        String header = request.getHeader("Authorization");
        CurrentUser user = null;
        if (header != null && header.startsWith("Bearer ")) {
            try {
                JwtService.Payload payload = jwtService.verify(header.substring(7).trim());
                if (!accounts.sessionValid(payload.sub(), payload.ver()))
                    throw new UnauthenticatedException("账号已停用或会话已失效，请重新登录");
                user = new CurrentUser(payload.sub(), payload.org(), payload.path(), payload.roles());
            } catch (UnauthenticatedException ex) {
                if (!publicRequest) {
                    writeUnauthorized(response, ex.getMessage());
                    return;
                }
            }
        }

        boolean requiresAuth = path.startsWith("/api/") && !publicRequest;
        if (requiresAuth && user == null) {
            writeUnauthorized(response, "未登录或登录已过期");
            return;
        }

        if (user != null) {
            UserContext.set(user);
        }
        try {
            chain.doFilter(request, response);
        } finally {
            UserContext.clear();
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(response.getWriter(), new AuthErrorBody(
                "COMMON_0401", message, null,
                java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                java.time.Instant.now().toString()));
    }

    public record AuthErrorBody(String code, String message, String detail, String traceId, String timestamp) {
    }
}
