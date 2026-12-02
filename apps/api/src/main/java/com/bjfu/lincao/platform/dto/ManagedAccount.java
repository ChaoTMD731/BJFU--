package com.bjfu.lincao.platform.dto;

public record ManagedAccount(String accountId, String accountName, String orgName,
                             String roleCodes, boolean active) {}
