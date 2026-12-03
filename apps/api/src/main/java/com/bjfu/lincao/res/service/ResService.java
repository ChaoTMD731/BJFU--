package com.bjfu.lincao.res.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;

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

    public ResService(ResMapper mapper) {
        this.mapper = mapper;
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
