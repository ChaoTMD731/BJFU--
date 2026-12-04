package com.bjfu.lincao.res.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.res.dto.ResDtos;
import com.bjfu.lincao.res.service.ResService;

/**
 * 资源管理只读接口（P1 第二条链路）：台账、变更流水、两个统计。
 * 组织范围由 @DataScope 注入；写入接口：批量改生长状态（一个事务写 N 条变动）。
 */
@RestController
@RequestMapping("/api/v1/res")
public class ResController {

    private final ResService service;

    public ResController(ResService service) {
        this.service = service;
    }

    @GetMapping("/resources")
    public PageResult<ResDtos.Resource> resources(
            @RequestParam(required = false) String regionId,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String growthStatus,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.resources(regionId, resourceType, growthStatus, keyword, page, size);
    }

    @GetMapping("/changes")
    public PageResult<ResDtos.Change> changes(
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) String regionId,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String changeType,
            @RequestParam(required = false) String changeKind,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.changes(resourceId, regionId, resourceType, changeType, changeKind, from, to, page, size);
    }

    @org.springframework.web.bind.annotation.PostMapping("/resources/batch-status")
    public ResDtos.BatchStatusResult batchStatus(
            @org.springframework.web.bind.annotation.RequestBody ResDtos.BatchStatusRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "Idempotency-Key", required = false) String key) {
        // 需求 §3.3：资源审核上线后，直写入口对客户端账号停用，统一走申请接口
        throw new com.bjfu.lincao.common.BusinessException(org.springframework.http.HttpStatus.FORBIDDEN,
                "AUTH_0403", "直写入口已停用，请使用 POST /api/v1/res/change-requests 提交申请");
    }

    @GetMapping("/statistics/region-stock")
    public ResStats stats(@RequestParam(required = false) String regionId,
                          @RequestParam(required = false) String regionType) {
        List<ResDtos.RegionStock> items = service.regionStock(regionId, regionType);
        return new ResStats(items, items.size());
    }

    @GetMapping("/statistics/type-summary")
    public ResTypeStats typeStats(@RequestParam(required = false) String orgId,
                                  @RequestParam(required = false) String resourceType,
                                  @RequestParam(required = false) String growthStatus) {
        List<ResDtos.TypeSummary> items = service.typeSummary(orgId, resourceType, growthStatus);
        return new ResTypeStats(items, items.size());
    }

    /** 区域存量列表（total = 条目数）。 */
    public record ResStats(List<ResDtos.RegionStock> items, int total) {
    }

    /** 类型汇总列表（total = 条目数）。 */
    public record ResTypeStats(List<ResDtos.TypeSummary> items, int total) {
    }
}
