package com.bjfu.lincao.res.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 资源变更申请与审批 DTO（契约：docs/api/paths/res.yaml）。
 * 申请提交只写申请与快照；审批通过才写台账与变动流水。
 */
public final class ResRequestDtos {

    private ResRequestDtos() {
    }

    /** 提交申请（复用批量状态请求的字段）。 */
    public record CreateRequest(List<String> resourceIds, String growthStatus, String reason) {
    }

    /** 审核请求：decision=APPROVE|REJECT；退回必须有 reason；version 用于乐观并发。 */
    public record ReviewRequest(String decision, String reason, Integer version) {
    }

    public record Actor(String accountId, String displayName) {
    }

    public record Item(String resourceId, String resourceCode, String speciesName,
                       String regionId, String regionName,
                       String beforeGrowthStatus, String afterGrowthStatus,
                       Integer quantity, BigDecimal areaHa) {
    }

    /** 申请摘要（列表用）。 */
    public record Summary(String requestId, String requestCode, String orgId, String status,
                          Integer version, String reason, String growthStatus, Integer itemCount,
                          Actor submittedBy, String submittedAt,
                          Actor reviewedBy, String reviewedAt, String reviewReason,
                          String appliedAt, Integer updated, List<String> changeIds,
                          List<String> actions) {
    }

    /** 申请详情（含逐项前后对比）。 */
    public record Detail(Summary summary, List<Item> items) {
    }
}
