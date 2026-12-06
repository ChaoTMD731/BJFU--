package com.bjfu.lincao.env.stats.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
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
 * 监测统计（F03）：桶级聚合 + 覆盖率 + 空桶补齐。
 *
 * 应采数口径（契约 §3.3，2026-12-03 细化）：
 *   1) 采样间隔固定 3600s（coverage.expectedIntervalSec 回给前端）；
 *   2) expectedCnt 只数"落在桶内且落在 [from,to) 内"的整点采样时刻：
 *      首桶/末桶被窗口截断时按实际区间算，30 分钟的桶若不含整点则为 0；
 *   3) missingCnt = max(0, expectedCnt - validCnt - invalidCnt)；
 *   4) 空桶补齐：只补 [max(from, firstAt 所在桶), min(to, lastAt 所在桶)] 之间，
 *      区间外不补（用 coverage 表达"数据到此为止"），避免大窗口膨胀。
 */
@Service
public class EnvStatsService {

    private static final int MAX_BUCKETS = 2000;
    private static final long SAMPLE_INTERVAL_SEC = 3600L;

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
        long stepSec = "day".equals(mode) ? 86400L : 3600L;
        long windowSec = java.time.Duration.between(fromTime, toTime).getSeconds();
        if (windowSec / stepSec > MAX_BUCKETS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "ENV_0422",
                    "时间窗口过大：最多 " + MAX_BUCKETS + " 个桶，请放大颗粒度（bucket=day）");
        }

        long fromEpoch = toEpoch(fromTime);
        long toEpoch = toEpoch(toTime);

        EnvStatsMapper.CoverageRow coverage = mapper.coverage(rid, sid, emptyToNull(metricType),
                emptyToNull(sourceType), fromTime, toTime);
        Long firstEpoch = coverage == null || coverage.getFirstAt() == null ? null : parseEpoch(coverage.getFirstAt());
        Long lastEpoch = coverage == null || coverage.getLastAt() == null ? null : parseEpoch(coverage.getLastAt());

        List<EnvStatsMapper.BucketRow> rows =
                mapper.aggregate(rid, sid, emptyToNull(metricType), emptyToNull(sourceType), fromTime, toTime, mode);

        Map<String, List<EnvStatsDtos.Bucket>> grouped = new LinkedHashMap<>();
        Map<String, String[]> meta = new LinkedHashMap<>();
        for (EnvStatsMapper.BucketRow row : rows) {
            String key = key(row.getRegionId(), row.getSensorId(), row.getMetricType(), row.getSourceType());
            meta.putIfAbsent(key, new String[]{row.getRegionId(), row.getSensorId(),
                    row.getMetricType(), row.getSourceType()});
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(toBucket(row, fromEpoch, toEpoch, stepSec));
        }

        // 空桶补齐：仅在覆盖区间内补；没有任何数据的序列不补
        if (firstEpoch != null && lastEpoch != null) {
            long fillStart = Math.max(fromEpoch, floorTo(firstEpoch, stepSec));
            long fillEnd = Math.min(toEpoch, ceilTo(lastEpoch + 1, stepSec));
            for (Map.Entry<String, List<EnvStatsDtos.Bucket>> entry : grouped.entrySet()) {
                entry.setValue(fillGaps(entry.getValue(), fillStart, fillEnd, stepSec, fromEpoch, toEpoch));
            }
        }

        List<EnvStatsDtos.Series> series = new ArrayList<>(grouped.size());
        for (Map.Entry<String, List<EnvStatsDtos.Bucket>> entry : grouped.entrySet()) {
            String[] m = meta.get(entry.getKey());
            series.add(new EnvStatsDtos.Series(m[0], m[1], m[2], GeoService.unitOf(m[2]), m[3], entry.getValue()));
        }

        EnvStatsDtos.Coverage cov = new EnvStatsDtos.Coverage(
                coverage == null ? null : coverage.getFirstAt(),
                coverage == null ? null : coverage.getLastAt(),
                (int) SAMPLE_INTERVAL_SEC);
        return new EnvStatsDtos.Response(cov, series);
    }

    private EnvStatsDtos.Bucket toBucket(EnvStatsMapper.BucketRow row, long fromEpoch, long toEpoch, long stepSec) {
        long bucketStart = parseEpoch(row.getBucketAt());
        long bucketEnd = parseEpoch(row.getBucketEnd());
        int valid = row.getValidCnt() == null ? 0 : row.getValidCnt();
        int invalid = row.getInvalidCnt() == null ? 0 : row.getInvalidCnt();
        int expected = expectedSamples(bucketStart, bucketEnd, fromEpoch, toEpoch);
        return new EnvStatsDtos.Bucket(row.getBucketAt(), row.getBucketEnd(), valid, invalid,
                expected, Math.max(0, expected - valid - invalid),
                row.getAvgValue(), row.getMinValue(), row.getMaxValue());
    }

    /**
     * 桶内"应有点数"：只数落在 [max(bucketStart, from), min(bucketEnd, to)) 内的整点采样时刻。
     * 整点以 Unix 纪元为基准（UTC 整点），与 collect_at 的存储粒度一致。
     */
    static int expectedSamples(long bucketStart, long bucketEnd, long fromEpoch, long toEpoch) {
        long start = Math.max(bucketStart, fromEpoch);
        long end = Math.min(bucketEnd, toEpoch);
        if (end <= start) {
            return 0;
        }
        long first = ceilTo(start, SAMPLE_INTERVAL_SEC);
        if (first >= end) {
            return 0;
        }
        return (int) ((end - first + SAMPLE_INTERVAL_SEC - 1) / SAMPLE_INTERVAL_SEC);
    }

    /** 在 [fillStart, fillEnd) 内补齐缺失桶；已存在桶保持原值。 */
    private List<EnvStatsDtos.Bucket> fillGaps(List<EnvStatsDtos.Bucket> existing,
                                               long fillStart, long fillEnd, long stepSec,
                                               long fromEpoch, long toEpoch) {
        Map<Long, EnvStatsDtos.Bucket> byStart = new LinkedHashMap<>();
        for (EnvStatsDtos.Bucket b : existing) {
            byStart.put(parseEpoch(b.bucketAt()), b);
        }
        List<EnvStatsDtos.Bucket> filled = new ArrayList<>();
        for (long start = floorTo(fillStart, stepSec); start < fillEnd; start += stepSec) {
            long end = start + stepSec;
            EnvStatsDtos.Bucket bucket = byStart.get(start);
            if (bucket == null) {
                int expected = expectedSamples(start, end, fromEpoch, toEpoch);
                bucket = new EnvStatsDtos.Bucket(formatIso(start), formatIso(end), 0, 0,
                        expected, expected, null, null, null);
            }
            filled.add(bucket);
        }
        return filled;
    }

    // ---- 时间工具：统一按 UTC 纪元换算 ----

    private static long toEpoch(LocalDateTime t) {
        return t.toEpochSecond(ZoneOffset.UTC);
    }

    private static long parseEpoch(String iso) {
        return OffsetDateTime.parse(iso).toEpochSecond();
    }

    private static long floorTo(long epoch, long step) {
        return Math.floorDiv(epoch, step) * step;
    }

    private static long ceilTo(long epoch, long step) {
        return Math.floorDiv(epoch + step - 1, step) * step;
    }

    private static String formatIso(long epoch) {
        return ZonedDateTime.ofInstant(java.time.Instant.ofEpochSecond(epoch), ZoneOffset.UTC)
                .toLocalDateTime().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'"))
                .replace("T00:00:00Z", "T00:00:00Z");
    }

    private static String key(String... parts) {
        return String.join("|", parts[0], parts[1], parts[2], parts[3]);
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
