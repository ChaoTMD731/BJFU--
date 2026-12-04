package com.bjfu.lincao.platform.service;

import java.util.Arrays;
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
    public AccountManagement(ManagedAccountMapper accounts) { this.accounts=accounts; }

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
