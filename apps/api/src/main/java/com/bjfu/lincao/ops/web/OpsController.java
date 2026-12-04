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
    public PageResult<OpsDtos.DeviceStatus> statuses(
            @PathVariable String deviceId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.statuses(deviceId, from, to, page, size);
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
    public OpsDtos.Maintenance create(@org.springframework.web.bind.annotation.RequestBody OpsDtos.MaintenanceCreate request) {
        service.requireWriteRole();
        return service.createMaintenance(request);
    }

    /** 离线设备列表（契约：{items,total}，无分页）。 */
    public record OfflineList(List<OpsDtos.OfflineDevice> items, int total) {
    }
}
