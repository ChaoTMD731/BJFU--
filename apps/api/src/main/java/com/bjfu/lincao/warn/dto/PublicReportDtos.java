package com.bjfu.lincao.warn.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 公众异常反馈 DTO（契约：docs/api/paths/warn.yaml）。
 * 公众是唯一提交角色；数据管理员在组织子树内核实（接受/退回）。
 */
public final class PublicReportDtos {

    private PublicReportDtos() {
    }

    /** 提交：类型 FIRE/PEST/ILLEGAL/OTHER；位置与区域可空（匿名/无定位）。 */
    public record SubmitRequest(String reportType, String description, String reporterName,
                               String reporterPhone, String regionId,
                               BigDecimal longitude, BigDecimal latitude) {
    }

    /** 核实：decision=ACCEPT|REJECT；退回必须给原因。 */
    public record ReviewRequest(String decision, String reason) {
    }

    public record Item(String reportId, String reportCode, String orgId,
                       String reporterName, String reporterPhone,
                       String regionId, String regionName,
                       BigDecimal longitude, BigDecimal latitude,
                       String reportType, String description, String reportStatus,
                       String convertedWarnId,
                       String reviewedBy, String reviewedByName, String reviewedAt, String reviewNote,
                       String createdAt, List<String> actions) {
    }
}
