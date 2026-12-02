package com.bjfu.lincao.platform.dto;

/**
 * 登录请求。字段名与 docs/api/openapi.yaml 的 LoginRequest 一致。
 */
public record LoginRequest(String accountName, String password) {
}
