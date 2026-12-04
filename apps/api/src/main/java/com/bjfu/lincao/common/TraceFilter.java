package com.bjfu.lincao.common;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 为每个请求生成 traceId：写入线程上下文与响应头 X-Trace-Id，供审计落库与前端排障。
 * 若请求已带 X-Trace-Id（网关透传），沿用调用方的值。
 */
@Component
public class TraceFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String incoming = request.getHeader("X-Trace-Id");
        String traceId = incoming == null || incoming.isBlank() ? TraceContext.start() : incoming.trim();
        if (incoming != null && !incoming.isBlank()) {
            TraceContext.clear();
            TraceContext.set(traceId);
        }
        response.setHeader("X-Trace-Id", traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            TraceContext.clear();
        }
    }
}
