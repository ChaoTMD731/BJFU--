package com.bjfu.lincao.common;

import java.util.UUID;

/**
 * 请求级追踪号（线程内）。由 TraceFilter 生成并写入响应头 X-Trace-Id，
 * 审计写入时取同一个值，保证「日志里的 traceId」能在响应里找到。
 */
public final class TraceContext {

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TraceContext() {
    }

    public static String start() {
        String traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        CURRENT.set(traceId);
        return traceId;
    }

    public static void set(String traceId) {
        CURRENT.set(traceId);
    }

    public static String current() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
