package com.bjfu.lincao.res.dto;

import java.math.BigDecimal;

/**
 * 资源管理只读 DTO（契约：docs/api/paths/res.yaml）。
 * quantity（棵）与 areaHa（公顷）互斥，绝不可相加。
 */
public final class ResDtos {

    private ResDtos() {
    }

    public record Resource(String resourceId, String resourceCode, String resourceType, String regionId,
                           String orgId, String speciesName, Integer quantity, BigDecimal areaHa,
                           String growthStatus, String plantedAt, String createdAt, String updatedAt) {
    }

    public record RegionStock(String regionId, String regionCode, String regionName, String regionType,
                              String orgId, Boolean isActive, Integer treeQuantity, BigDecimal grassAreaHa,
                              Integer resourceCount, String lastUpdatedAt) {
    }

    public record TypeSummary(String orgId, String resourceType, String growthStatus, Integer resourceCount,
                              Integer totalQuantity, BigDecimal totalAreaHa, String lastUpdatedAt) {
    }

    public record Change(String changeId, String resourceId, String resourceCode, String speciesName,
                         String resourceType, String changeType, String changeKind, String changeReason,
                         Integer quantityBefore, Integer quantityAfter,
                         BigDecimal areaBeforeHa, BigDecimal areaAfterHa,
                         String growthBefore, String growthAfter,
                         String regionBefore, String regionBeforeName,
                         String regionAfter, String regionAfterName,
                         String operatorId, String operatorName, String changedAt,
                         String batchId, String orgId) {
    }
}
