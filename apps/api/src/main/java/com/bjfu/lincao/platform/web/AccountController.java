package com.bjfu.lincao.platform.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.core.directory.dto.AccountDirectoryOptions;
import com.bjfu.lincao.platform.dto.CreateAccountRequest;
import com.bjfu.lincao.platform.dto.ManagedAccount;
import com.bjfu.lincao.platform.service.AccountManagement;

@RestController
@RequestMapping("/api/v1/platform/accounts")
public class AccountController {
    private final AccountManagement management;
    public AccountController(AccountManagement management) { this.management=management; }
    public record ChangeStatus(Boolean active) {}
    public record RemoteAccessCode(String code) {}
    @GetMapping
    public PageResult<ManagedAccount> accounts(@RequestParam(defaultValue="1") int page,
                                               @RequestParam(defaultValue="20") int size) {
        return management.list(page,size);
    }
    @GetMapping("/creation-options")
    public AccountDirectoryOptions creationOptions() {
        return management.creationOptions();
    }
    @PostMapping
    public ResponseEntity<ManagedAccount> create(@RequestBody CreateAccountRequest request) {
        return ResponseEntity.status(201).body(management.create(request));
    }
    @DeleteMapping("/{accountId}")
    public ResponseEntity<Void> delete(@PathVariable String accountId) {
        management.delete(Long.parseLong(accountId));
        return ResponseEntity.noContent().build();
    }
    @GetMapping("/remote-access-code")
    public ResponseEntity<RemoteAccessCode> remoteAccessCode() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new RemoteAccessCode(management.remoteAccessCode()));
    }
    @PutMapping("/{accountId}/status")
    public ManagedAccount status(@PathVariable String accountId,@RequestBody ChangeStatus body) {
        return management.change(Long.parseLong(accountId),body.active());
    }
}
