package com.bjfu.lincao.platform.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.bjfu.lincao.common.*;
import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.PasswordHasher;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.core.directory.dto.AccountDirectoryOptions;
import com.bjfu.lincao.core.directory.service.AccountDirectory;
import com.bjfu.lincao.platform.dto.CreateAccountRequest;
import com.bjfu.lincao.platform.dto.ManagedAccount;
import com.bjfu.lincao.platform.mapper.ManagedAccountMapper;

@Service
public class AccountManagement {
    private static final String ADMIN = "SYS_ADMIN";
    private static final Set<String> CREATABLE_ROLES = Set.of("DATA_ADMIN", "RANGER", "SUPERVISOR", "PUBLIC");
    private static final SecureRandom IDS = new SecureRandom();
    private enum AuditAction { INSERT, DELETE }

    private final ManagedAccountMapper accounts;
    private final AccountDirectory directory;
    private final String remoteAccessCodeFile;

    public AccountManagement(ManagedAccountMapper accounts, AccountDirectory directory,
                             @Value("${lincao.remote-access-code-file:}") String remoteAccessCodeFile) {
        this.accounts = accounts;
        this.directory = directory;
        this.remoteAccessCodeFile = remoteAccessCodeFile;
    }

    public boolean sessionValid(String id, long version) {
        Long current=accounts.activeVersion(Long.parseLong(id));
        return current != null && current == version;
    }

    private CurrentUser requireAdmin() {
        CurrentUser user = UserContext.require();
        if (!user.hasRole(ADMIN))
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "仅系统管理员可以管理账号");
        return user;
    }
    public PageResult<ManagedAccount> list(int page,int size) {
        requireAdmin();
        if(page<1 || size<1 || size>100) throw new IllegalArgumentException("分页参数超出范围");
        return PageResult.of(accounts.list(size,(long)(page-1)*size),accounts.count(),page,size);
    }

    public AccountDirectoryOptions creationOptions() {
        requireAdmin();
        return directory.options();
    }

    @Transactional
    public ManagedAccount create(CreateAccountRequest request) {
        CurrentUser operator = requireAdmin();
        String name = request.accountName() == null ? "" : request.accountName().strip();
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{2,63}")) {
            throw new IllegalArgumentException("账号须为 3 到 64 位英文字母、数字、点、下划线或短横线，并以字母或数字开头");
        }
        String password = request.password();
        if (password == null || password.isBlank() || password.length() < 12 || password.length() > 128) {
            throw new IllegalArgumentException("初始密码须为 12 到 128 个字符");
        }
        List<String> roles = request.roles();
        if (roles == null || roles.isEmpty() || roles.size() > CREATABLE_ROLES.size()
                || roles.stream().anyMatch(role -> role == null || !CREATABLE_ROLES.contains(role))) {
            throw new IllegalArgumentException("请选择可分配的普通角色");
        }
        if (roles.stream().distinct().count() != roles.size()) {
            throw new IllegalArgumentException("角色不能重复");
        }
        long orgId = Long.parseLong(request.orgId());
        if (!directory.organizationAvailable(orgId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "AUTH_0404", "所属单位不存在或不可管理");
        }
        Long personId = request.personId() == null ? null : Long.parseLong(request.personId());
        if (personId == null && roles.stream().anyMatch(role -> !"PUBLIC".equals(role))) {
            throw new IllegalArgumentException("业务角色需要关联所属单位的在职人员");
        }
        if (personId != null && !directory.personAvailable(personId, orgId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "AUTH_0404", "关联人员不存在或不在所选单位");
        }
        long id = IDS.nextLong(1, Long.MAX_VALUE);
        long operatorId = Long.parseLong(operator.accountId());
        try {
            accounts.create(id, name, PasswordHasher.hash(password), orgId, personId);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(HttpStatus.CONFLICT, "AUTH_0409", "登录名已被占用");
        }
        for (String role : roles) {
            if (accounts.grantRole(id, role, operatorId) != 1) {
                throw new BusinessException(HttpStatus.CONFLICT, "AUTH_0409", "所选角色暂不可分配");
            }
        }
        audit(id, AuditAction.INSERT, operator);
        return accounts.find(id);
    }

    public String remoteAccessCode() {
        requireAdmin();
        if (!remoteAccessCodeFile.isBlank()) {
            try {
                String code = Files.readString(Path.of(remoteAccessCodeFile)).strip();
                if (code.matches("[A-Za-z0-9_-]{24}")) return code;
            } catch (IOException | InvalidPathException ex) {
                throw remoteAccessUnavailable();
            }
        }
        throw remoteAccessUnavailable();
    }

    private BusinessException remoteAccessUnavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_0503", "远程访问安全码暂不可用，请确认组员入口已配置");
    }
    @Transactional
    public ManagedAccount change(long id, Boolean active) {
        requireAdmin();
        if(active==null) throw new IllegalArgumentException("请选择账号状态");
        requireManageable(id);
        accounts.setActive(id,active);
        return requireManageable(id);
    }

    @Transactional
    public void delete(long id) {
        CurrentUser operator = requireAdmin();
        requireManageable(id);
        if (accounts.archive(id) != 1) {
            throw new BusinessException(HttpStatus.CONFLICT, "AUTH_0409", "账号已变更，请刷新后重试");
        }
        audit(id, AuditAction.DELETE, operator);
    }

    private ManagedAccount requireManageable(long id) {
        ManagedAccount target = accounts.find(id);
        if (target == null) throw new BusinessException(HttpStatus.NOT_FOUND, "AUTH_0404", "找不到该账号");
        if (List.of(target.roleCodes().split(",")).contains(ADMIN)) {
            throw new BusinessException(HttpStatus.CONFLICT, "AUTH_0409", "管理员账号受保护");
        }
        return target;
    }

    private void audit(long target, AuditAction action, CurrentUser operator) {
        accounts.audit(IDS.nextLong(1, Long.MAX_VALUE), Long.toString(target), action.name(),
                Long.parseLong(operator.accountId()), operator.orgId(), TraceContext.current());
    }

    /** 供其它域取"当前账号对应的人员"，用于写操作的 operator/maintainer/handler。 */
    public Long personIdOf(long accountId) {
        return accounts.findPersonId(accountId);
    }
}
