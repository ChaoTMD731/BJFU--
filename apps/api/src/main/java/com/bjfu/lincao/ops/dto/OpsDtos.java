package com.bjfu.lincao.ops.dto;

import java.math.BigDecimal;

/**
 * 设备运维只读 DTO（契约：docs/api/paths/ops.yaml）。
 * regionId 是采集时快照；batteryPct 仅便携设备（ALARM）有值。
 */
public final class OpsDtos {

    private OpsDtos() {
    }

    public record DeviceStatus(String statusId, String deviceId, String regionId, String collectAt,
                               String runStatus, Integer batteryPct, Integer signalStrength,
                               String sourceType) {
    }

    public record OfflineDevice(String deviceId, String deviceCode, String deviceName, String deviceType,
                                String regionId, String lastReportedAt, Integer offlineHours) {
    }

    /** 登记维修/巡检：beforeStatus 省略时由服务端按开始时刻最近状态回填。 */
    public record MaintenanceCreate(String deviceId, String maintenanceType, String plannedAt,
                                    String startedAt, String finishedAt, String maintainerId,
                                    String beforeStatus, String afterStatus, String content,
                                    String result, java.math.BigDecimal cost) {
    }

    public record Maintenance(String maintenanceId, String maintenanceCode, String deviceId, String deviceCode,
                              String deviceName, String maintenanceType, String startedAt, String finishedAt,
                              String maintainerId, String maintainerName,
                              String beforeStatus, String afterStatus, String content, String result,
                              BigDecimal cost) {
    }
}
