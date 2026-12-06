package com.bjfu.lincao.platform.dto;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;

public record CreateAccountRequest(String accountName, @JsonProperty(access=JsonProperty.Access.WRITE_ONLY) String password,
                                   String orgId, String personId, List<String> roles) {
    @Override
    public String toString() {
        return "CreateAccountRequest[accountName=" + accountName + ", orgId=" + orgId + "]";
    }
}
