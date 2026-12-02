package com.bjfu.lincao.common.security;

import java.util.List;

/**
 * 登录态（线程内）。由 {@link JwtAuthFilter} 写入，请求结束清理。
 */
public record CurrentUser(String accountId, long orgId, String orgPath, List<String> roles) {

    public boolean hasRole(String roleCode) {
        return roles != null && roles.contains(roleCode);
    }
}
