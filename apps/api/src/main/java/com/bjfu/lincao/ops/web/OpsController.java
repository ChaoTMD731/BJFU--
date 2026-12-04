package com.bjfu.lincao.ops.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.ops.dto.OpsDtos;
import com.bjfu.lincao.ops.service.OpsService;

/**
 * 设备运维只读接口（P1 第三条链路）：状态时间线、离线设备、维护履历。
 * 组织范围由 @DataScope 注入；写接口（POST /ops/maintenances）留待后续。
 */
@RestController
@RequestMapping("/api/v1/ops")
public class OpsController {

    private final OpsService service;

    public OpsController(OpsService service) {
        this.service = service;
    }

    @GetMapping("/devices/{deviceId}/status")
    public StatusPage statuses(
            @PathVariable String deviceId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResult<OpsDtos.DeviceStatus> pageResult = service.statuses(deviceId, from, to, page, size);
        java.util.List<String> actions = new java.util.ArrayList<>();
        com.bjfu.lincao.common.security.CurrentUser user =
                com.bjfu.lincao.common.security.UserContext.get();
        if (user != null && (user.hasRole("RANGER") || user.hasRole("DATA_ADMIN") || user.hasRole("SYS_ADMIN"))) {
            actions.add("recordMaintenance");
        }
        return new StatusPage(pageResult.items(), (int) pageResult.total(), pageResult.page(),
                pageResult.size(), actions);
    }

    /** 状态分页（契约字段 + actions）。 */
    public record StatusPage(java.util.List<OpsDtos.DeviceStatus> items, int total, int page, int size,
                             java.util.List<String> actions) {
    }

    @GetMapping("/devices/offline")
    public OfflineList offline() {
        List<OpsDtos.OfflineDevice> items = service.offlineDevices();
        return new OfflineList(items, items.size());
    }

    @GetMapping("/maintenances")
    public PageResult<OpsDtos.Maintenance> maintenances(
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String maintenanceType,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.maintenances(deviceId, maintenanceType, from, to, page, size);
    }

    @org.springframework.web.bind.annotation.PostMapping("/maintenances")
    public org.springframework.http.ResponseEntity<OpsDtos.Maintenance> create(
            @org.springframework.web.bind.annotation.RequestBody OpsDtos.MaintenanceCreate request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "Idempotency-Key", required = false) String key) {
        service.requireWriteRole();
        OpsService.CreateResult result = service.createMaintenance(request, key);
        org.springframework.http.HttpStatus status = result.created()
                ? org.springframework.http.HttpStatus.CREATED
                : org.springframework.http.HttpStatus.OK;
        return org.springframework.http.ResponseEntity.status(status).body(result.record());
    }

    /** 离线设备列表（契约：{items,total}，无分页）。 */
    public record OfflineList(List<OpsDtos.OfflineDevice> items, int total) {
    }
}
