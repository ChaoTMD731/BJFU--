package com.bjfu.lincao.ops.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.ops.dto.OpsDtos;
import com.bjfu.lincao.ops.mapper.OpsMapper;

/**
 * 设备运维只读服务：状态时间线、离线设备、维护履历。
 * "离线"以 v_ops_offline_device 为准（最后一次上报超过阈值），不在应用层重算。
 */
@Service
public class OpsService {

    private static final int MAX_SIZE = 100;

    private final OpsMapper mapper;

    public OpsService(OpsMapper mapper) {
        this.mapper = mapper;
    }

    public PageResult<OpsDtos.DeviceStatus> statuses(String deviceIdText, String from, String to,
                                                     int page, int size) {
        checkPage(page, size);
        long deviceId = parseId(deviceIdText, "deviceId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime == null && toTime == null) {
            // 未填时间窗：默认最近 24 小时（UTC 整点对齐），避免一次拉全量历史
            toTime = LocalDateTime.now(ZoneOffset.UTC).withMinute(0).withSecond(0).withNano(0).plusHours(1);
            fromTime = toTime.minusHours(24);
        }
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<OpsDtos.DeviceStatus> items = mapper.statuses(deviceId, fromTime, toTime, size, offset);
        if (items.isEmpty() && mapper.countStatuses(deviceId, fromTime, toTime) == 0) {
            // 设备不存在 / 不在可见范围 / 该区间无状态：统一 404，避免用空列表泄露设备是否存在
            throw new BusinessException(HttpStatus.NOT_FOUND, "OPS_0404", "找不到该设备的状态记录");
        }
        return PageResult.of(items, mapper.countStatuses(deviceId, fromTime, toTime), page, size);
    }

    public List<OpsDtos.OfflineDevice> offlineDevices() {
        return mapper.offlineDevices();
    }

    public PageResult<OpsDtos.Maintenance> maintenances(String deviceId, String maintenanceType,
                                                        String from, String to, int page, int size) {
        checkPage(page, size);
        Long did = parseIdOrNull(deviceId, "deviceId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<OpsDtos.Maintenance> items = mapper.maintenances(did, emptyToNull(maintenanceType),
                fromTime, toTime, size, offset);
        long total = mapper.countMaintenances(did, emptyToNull(maintenanceType), fromTime, toTime);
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

    private long parseId(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(name + " 必填");
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须是数字字符串");
        }
    }

    private Long parseIdOrNull(String raw, String name) {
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
