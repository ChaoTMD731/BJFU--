package com.bjfu.lincao.platform.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.JwtService;
import com.bjfu.lincao.common.security.PasswordHasher;
import com.bjfu.lincao.common.security.UnauthenticatedException;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.platform.dto.LoginRequest;
import com.bjfu.lincao.platform.dto.LoginResponse;
import com.bjfu.lincao.platform.mapper.AccountMapper;

@Service
public class AuthService {

    /** 连续失败 5 次锁定 15 分钟（与表字段 fail_count / locked_until 对应）。 */
    private static final int MAX_FAIL = 5;
    private static final int LOCK_MINUTES = 15;

    private final AccountMapper accountMapper;
    private final JwtService jwtService;

    public AuthService(AccountMapper accountMapper, JwtService jwtService) {
        this.accountMapper = accountMapper;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {
        if (request == null || isBlank(request.accountName()) || isBlank(request.password())) {
            throw new IllegalArgumentException("账号与口令不能为空");
        }
        String accountName = request.accountName().trim();
        AccountMapper.AccountRow row = accountMapper.findByAccountName(accountName);
        // 账号不存在与口令错误返回同一提示，避免枚举账号
        if (row == null) {
            throw new UnauthenticatedException("账号或口令错误");
        }
        if (Boolean.FALSE.equals(row.getIsActive())) {
            throw new UnauthenticatedException("账号已停用");
        }
        LocalDateTime lockedUntil = row.getLockedUntil();
        if (lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new UnauthenticatedException("账号已锁定，请 " + LOCK_MINUTES + " 分钟后再试");
        }
        if (!PasswordHasher.matches(request.password(), row.getPasswordHash())) {
            accountMapper.markLoginFailure(row.getAccountId(), MAX_FAIL, LOCK_MINUTES);
            throw new UnauthenticatedException("账号或口令错误");
        }

        List<String> roles = accountMapper.findRoleCodes(row.getAccountId());
        AccountMapper.OrgRow org = accountMapper.findOrg(row.getOrgId());
        String orgPath = org == null ? null : org.getOrgPath();
        if (orgPath == null) {
            throw new IllegalStateException("账号所属组织缺少 org_path");
        }
        String token = jwtService.issue(String.valueOf(row.getAccountId()), row.getOrgId(), orgPath, roles, row.getSessionVersion());
        accountMapper.markLoginSuccess(row.getAccountId());

        return new LoginResponse(token, "Bearer", jwtService.ttlSeconds(),
                profile(row, orgPath, roles));
    }

    /** 当前登录账号的画像；令牌里已有 org/roles，这里只补齐展示字段。 */
    public LoginResponse.AccountProfile me() {
        CurrentUser user = UserContext.require();
        long accountId = Long.parseLong(user.accountId());
        AccountMapper.AccountRow row = accountMapper.findById(accountId);
        String personName = row != null && row.getPersonId() != null
                ? accountMapper.findPersonName(row.getPersonId()) : null;
        AccountMapper.OrgRow org = accountMapper.findOrg(user.orgId());
        return new LoginResponse.AccountProfile(
                user.accountId(),
                row == null ? null : row.getAccountName(),
                row == null || row.getPersonId() == null ? null : String.valueOf(row.getPersonId()),
                personName,
                String.valueOf(user.orgId()),
                org == null ? null : org.getOrgName(),
                user.orgPath(),
                user.roles());
    }

    private LoginResponse.AccountProfile profile(AccountMapper.AccountRow row, String orgPath, List<String> roles) {
        AccountMapper.OrgRow org = accountMapper.findOrg(row.getOrgId());
        String personName = row.getPersonId() == null ? null : accountMapper.findPersonName(row.getPersonId());
        return new LoginResponse.AccountProfile(
                String.valueOf(row.getAccountId()),
                row.getAccountName(),
                row.getPersonId() == null ? null : String.valueOf(row.getPersonId()),
                personName,
                String.valueOf(row.getOrgId()),
                org == null ? null : org.getOrgName(),
                orgPath,
                roles);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
