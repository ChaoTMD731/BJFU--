package com.bjfu.lincao.res.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.res.dto.ResDtos;
import com.bjfu.lincao.res.mapper.ResMapper;

/**
 * 资源管理只读服务：台账、变更流水、区域存量、类型汇总。
 * 单位纪律：树木按"棵"、草地按"公顷"，两者分列且不可相加。
 */
@Service
public class ResService {

    private static final int MAX_SIZE = 100;

    private final ResMapper mapper;
    private final com.bjfu.lincao.platform.service.AccountManagement accounts;

    public ResService(ResMapper mapper, com.bjfu.lincao.platform.service.AccountManagement accounts) {
        this.mapper = mapper;
        this.accounts = accounts;
    }

    /**
     * 批量改生长状态：一个事务写 N 条变动 + 更新台账。
     * 幂等：同一 Idempotency-Key（batch_id）重放返回首次结果，不重复记账。
     */
    @org.springframework.transaction.annotation.Transactional
    public ResDtos.BatchStatusResult batchStatus(ResDtos.BatchStatusRequest request, String idempotencyKey) {
        requireWriteRole();
        if (request == null || request.resourceIds() == null || request.resourceIds().isEmpty()) {
            throw new IllegalArgumentException("resourceIds 不能为空");
        }
        if (request.resourceIds().size() > 100) {
            throw new IllegalArgumentException("resourceIds 最多 100 条");
        }
        java.util.Set<String> seen = new java.util.LinkedHashSet<>(request.resourceIds());
        if (seen.size() != request.resourceIds().size()) {
            throw new IllegalArgumentException("resourceIds 存在重复");
        }
        String growth = request.growthStatus() == null ? null : request.growthStatus().trim().toUpperCase();
        if (!"SEEDLING".equals(growth) && !"GROWING".equals(growth) && !"MATURE".equals(growth)) {
            throw new IllegalArgumentException("growthStatus 只支持 SEEDLING / GROWING / MATURE");
        }
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.length() < 2 || reason.length() > 255) {
            throw new IllegalArgumentException("reason 长度必须在 2..255");
        }
        String batchId = (idempotencyKey == null || idempotencyKey.isBlank())
                ? "BATCH-" + java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                : idempotencyKey.trim();
        if (batchId.length() > 64) {
            throw new IllegalArgumentException("Idempotency-Key 最长 64 字符");
        }
        // 幂等：同批次已写过就原样返回
        long existed = mapper.countBatch(batchId);
        if (existed > 0) {
            java.util.List<String> ids = mapper.changeIdsOfBatch(batchId);
            return new ResDtos.BatchStatusResult(batchId, ids.size(), ids);
        }
        long operatorId = requireOperator();
        java.util.List<String> changeIds = new java.util.ArrayList<>();
        for (String raw : request.resourceIds()) {
            long resourceId = parseId(raw, "resourceId");
            ResMapper.ResRowForUpdate row = mapper.selectForUpdate(resourceId,
                    com.bjfu.lincao.common.security.UserContext.require().orgPath());
            if (row == null) {
                throw new BusinessException(org.springframework.http.HttpStatus.NOT_FOUND, "RES_0404",
                        "资源不存在或不在数据范围：" + raw);
            }
            if (growth.equals(row.getGrowthStatus())) {
                continue; // 状态未变化，不记账
            }
            long changeId = com.bjfu.lincao.common.IdGen.next();
            mapper.updateGrowth(resourceId, growth);
            mapper.insertBatchChange(changeId, resourceId, Long.parseLong(row.getOrgId()),
                    row.getResourceType(), reason, row.getQuantity(), row.getAreaHa(),
                    row.getGrowthStatus(), growth, Long.parseLong(row.getRegionId()),
                    operatorId, batchId);
            changeIds.add(String.valueOf(changeId));
        }
        return new ResDtos.BatchStatusResult(batchId, changeIds.size(), changeIds);
    }

    /** 批量改状态的角色门槛：数据管理员 / 系统管理员。 */
    private void requireWriteRole() {
        com.bjfu.lincao.common.security.CurrentUser user =
                com.bjfu.lincao.common.security.UserContext.require();
        if (!user.hasRole("DATA_ADMIN") && !user.hasRole("SYS_ADMIN")) {
            throw new BusinessException(org.springframework.http.HttpStatus.FORBIDDEN, "RES_0403",
                    "当前角色无权修改资源状态");
        }
    }

    private long requireOperator() {
        com.bjfu.lincao.common.security.CurrentUser user =
                com.bjfu.lincao.common.security.UserContext.require();
        Long personId = accounts.personIdOf(Long.parseLong(user.accountId()));
        if (personId == null) {
            throw new BusinessException(org.springframework.http.HttpStatus.FORBIDDEN, "RES_0403",
                    "当前账号未绑定人员，无法登记变动");
        }
        return personId;
    }

    public PageResult<ResDtos.Resource> resources(String regionId, String resourceType, String growthStatus,
                                                  String keyword, int page, int size) {
        checkPage(page, size);
        Long rid = parseId(regionId, "regionId");
        String kw = emptyToNull(keyword);
        int offset = (page - 1) * size;
        List<ResDtos.Resource> items =
                mapper.resources(rid, emptyToNull(resourceType), emptyToNull(growthStatus), kw, size, offset);
        long total = mapper.countResources(rid, emptyToNull(resourceType), emptyToNull(growthStatus), kw);
        return PageResult.of(items, total, page, size);
    }

    public List<ResDtos.RegionStock> regionStock(String regionId, String regionType) {
        return mapper.regionStock(parseId(regionId, "regionId"), emptyToNull(regionType));
    }

    public List<ResDtos.TypeSummary> typeSummary(String orgId, String resourceType, String growthStatus) {
        return mapper.typeSummary(parseId(orgId, "orgId"), emptyToNull(resourceType), emptyToNull(growthStatus));
    }

    public PageResult<ResDtos.Change> changes(String resourceId, String regionId, String resourceType,
                                              String changeType, String changeKind,
                                              String from, String to, int page, int size) {
        checkPage(page, size);
        Long rid = parseId(resourceId, "resourceId");
        Long gid = parseId(regionId, "regionId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<ResDtos.Change> items = mapper.changes(rid, gid, emptyToNull(resourceType),
                emptyToNull(changeType), emptyToNull(changeKind), fromTime, toTime, size, offset);
        long total = mapper.countChanges(rid, gid, emptyToNull(resourceType),
                emptyToNull(changeType), emptyToNull(changeKind), fromTime, toTime);
        return PageResult.of(items, total, page, size);
    }

    private void checkPage(int page, int size) {
        if (page < 1) {
            throw new IllegalArgumentException("page 必须 >= 1");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size 必须在 1.." + MAX_SIZE + " 之间");
        }
    }

    private Long parseId(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须是数字字符串");
        }
    }

    private LocalDateTime parseUtc(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (Exception ex) {
            throw new IllegalArgumentException(name + " 必须是 ISO-8601 时间，例如 2026-12-01T00:00:00Z");
        }
    }

    private String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
