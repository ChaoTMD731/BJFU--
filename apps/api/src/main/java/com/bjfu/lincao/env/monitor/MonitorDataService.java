package com.bjfu.lincao.env.monitor;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.env.monitor.mapper.MonitorDataMapper;

@Service
public class MonitorDataService {

    private static final int MAX_SIZE = 100;

    private final MonitorDataMapper monitorDataMapper;

    public MonitorDataService(MonitorDataMapper monitorDataMapper) {
        this.monitorDataMapper = monitorDataMapper;
    }

    public PageResult<MonitorData> list(String sensorId, String regionId, String from, String to,
                                        int page, int size) {
        if (page < 1) {
            throw new IllegalArgumentException("page 必须 >= 1");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size 必须在 1.." + MAX_SIZE + " 之间");
        }
        Long sid = parseId(sensorId, "sensorId");
        Long rid = parseId(regionId, "regionId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<MonitorData> items = monitorDataMapper.findPage(sid, rid, fromTime, toTime, size, offset);
        long total = monitorDataMapper.count(sid, rid, fromTime, toTime);
        return PageResult.of(items, total, page, size);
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

    /** 接受 ISO-8601（带 Z 或偏移量），统一换算为 UTC 的 LocalDateTime。 */
    private LocalDateTime parseUtc(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (Exception ex) {
            throw new IllegalArgumentException(name + " 必须是 ISO-8601 时间，例如 2024-01-01T00:00:00Z");
        }
    }
}
