package com.bjfu.lincao.core.directory.service;

import com.bjfu.lincao.core.directory.dto.AccountDirectoryOptions;
import com.bjfu.lincao.core.directory.mapper.AccountDirectoryMapper;
import org.springframework.stereotype.Service;

@Service
public class AccountDirectory {
    private final AccountDirectoryMapper directory;

    public AccountDirectory(AccountDirectoryMapper directory) {
        this.directory = directory;
    }

    public AccountDirectoryOptions options() {
        return new AccountDirectoryOptions(directory.organizations(), directory.people());
    }

    public boolean organizationAvailable(long orgId) {
        return directory.organizationAvailable(orgId) == 1;
    }

    public boolean personAvailable(long personId, long orgId) {
        return directory.personAvailable(personId, orgId) == 1;
    }
}
