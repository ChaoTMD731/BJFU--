package com.bjfu.lincao.env.stats.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.core.geo.service.GeoService;
import com.bjfu.lincao.env.stats.dto.EnvStatsDtos;
import com.bjfu.lincao.env.stats.mapper.EnvStatsMapper;

/**
 * 监测统计（F03）：桶级聚合 + 覆盖信息。
 *
 * 应采数口径（契约 §3.3）：
 *   expectedCnt = 桶内按预期间隔应产生的时隙数（首批统一按 3600s/个）
 *   missingCnt  = max(0, expectedCnt - validCnt - invalidCnt)
 */
@Service
public class EnvStatsService {

    private static final int MAX_BUCKETS = 2000;
    private static final int INTERVAL_SECONDS = 3600;

    private final EnvStatsMapper mapper;

    public EnvStatsService(EnvStatsMapper mapper) {
        this.mapper = mapper;
    }

    public EnvStatsDtos.Response statistics(String regionId, String sensorId, String metricType,
                                            String sourceType, String from, String to, String bucket) {
        Long rid = parseId(regionId, "regionId");
        Long sid = parseId(sensorId, "sensorId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime == null || toTime == null) {
            throw new IllegalArgumentException("from 与 to 必填（半开区间 [from, to)）");
        }
        if (!fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to");
        }
        String mode = bucket == null || bucket.isBlank() ? "hour" : bucket.trim().toLowerCase();
        if (!"hour".equals(mode) && !"day".equals(mode)) {
            throw new IllegalArgumentException("bucket 只支持 hour 或 day");
        }

        long seconds = java.time.Duration.between(fromTime, toTime).getSeconds();
        long bucketSeconds = "day".equals(mode) ? 86400L : 3600L;
        long expectedBuckets = Math.max(1, seconds / bucketSeconds);
        if (expectedBuckets > MAX_BUCKETS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "ENV_0422",
                    "时间窗口过大：最多 " + MAX_BUCKETS + " 个桶，请放大颗粒度（bucket=day）");
        }

        List<EnvStatsMapper.BucketRow> rows =
                mapper.aggregate(rid, sid, emptyToNull(metricType), emptyToNull(sourceType), fromTime, toTime, mode);
        Map<String, List<EnvStatsDtos.Bucket>> grouped = new LinkedHashMap<>();
        Map<String, String[]> meta = new LinkedHashMap<>();
        for (EnvStatsMapper.BucketRow row : rows) {
            String key = row.getRegionId() + "|" + row.getSensorId() + "|" + row.getMetricType() + "|" + row.getSourceType();
            meta.putIfAbsent(key, new String[]{row.getRegionId(), row.getSensorId(),
                    row.getMetricType(), row.getSourceType()});
            int valid = row.getValidCnt() == null ? 0 : row.getValidCnt();
            int invalid = row.getInvalidCnt() == null ? 0 : row.getInvalidCnt();
            int expected = "day".equals(mode) ? 24 : 1;
            int missing = Math.max(0, expected - valid - invalid);
            grouped.computeIfAbsent(key, k -> new ArrayList<>())
                    .add(new EnvStatsDtos.Bucket(row.getBucketAt(), row.getBucketEnd(),
                            valid, invalid, expected, missing,
                            row.getAvgValue(), row.getMinValue(), row.getMaxValue()));
        }

        List<EnvStatsDtos.Series> series = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<EnvStatsDtos.Bucket>> entry : grouped.entrySet()) {
            String[] m = meta.get(entry.getKey());
            series.add(new EnvStatsDtos.Series(m[0], m[1], m[2], GeoService.unitOf(m[2]), m[3], entry.getValue()));
        }

        EnvStatsMapper.CoverageRow coverage = mapper.coverage(rid, sid, emptyToNull(metricType),
                emptyToNull(sourceType), fromTime, toTime);
        EnvStatsDtos.Coverage cov = new EnvStatsDtos.Coverage(
                coverage == null ? null : coverage.getFirstAt(),
                coverage == null ? null : coverage.getLastAt(),
                INTERVAL_SECONDS);
        return new EnvStatsDtos.Response(cov, series);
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
            throw new IllegalArgumentException(name + " 必须是 ISO-8601 时间，例如 2026-11-29T00:00:00Z");
        }
    }

    private String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
