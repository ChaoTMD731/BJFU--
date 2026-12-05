package com.bjfu.lincao.platform.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.bjfu.lincao.common.*;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.platform.dto.ManagedAccount;
import com.bjfu.lincao.platform.mapper.ManagedAccountMapper;

@Service
public class AccountManagement {
    private final ManagedAccountMapper accounts;
    private final String remoteAccessCodeFile;

    public AccountManagement(ManagedAccountMapper accounts,
                             @Value("${lincao.remote-access-code-file:}") String remoteAccessCodeFile) {
        this.accounts = accounts;
        this.remoteAccessCodeFile = remoteAccessCodeFile;
    }

    public boolean sessionValid(String id, long version) {
        Long current=accounts.activeVersion(Long.parseLong(id));
        return current != null && current == version;
    }

    private void requireAdmin() {
        if (!UserContext.require().hasRole("SYS_ADMIN"))
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "仅系统管理员可以管理账号");
    }
    public PageResult<ManagedAccount> list(int page,int size) {
        requireAdmin();
        if(page<1 || size<1 || size>100) throw new IllegalArgumentException("分页参数超出范围");
        return PageResult.of(accounts.list(size,(long)(page-1)*size),accounts.count(),page,size);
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
        ManagedAccount target=accounts.find(id);
        if(target==null) throw new BusinessException(HttpStatus.NOT_FOUND,"AUTH_0404","找不到该账号");
        if(Arrays.asList(target.roleCodes().split(",")).contains("SYS_ADMIN"))
            throw new BusinessException(HttpStatus.CONFLICT,"AUTH_0409","管理员账号受保护");
        accounts.setActive(id,active);
        return accounts.find(id);
    }

    /** 供其它域取"当前账号对应的人员"，用于写操作的 operator/maintainer/handler。 */
    public Long personIdOf(long accountId) {
        return accounts.findPersonId(accountId);
    }
}
