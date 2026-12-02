package com.bjfu.lincao.platform.dto;

import java.util.List;

/**
 * 登录结果：令牌 + 账号画像。ID 一律字符串化（AGENTS.md §3 规则 4）。
 */
public record LoginResponse(String token, String tokenType, long expiresIn, AccountProfile account) {

    public record AccountProfile(String accountId, String accountName, String personId, String personName,
                                 String orgId, String orgName, String orgPath, List<String> roles) {
    }
}
