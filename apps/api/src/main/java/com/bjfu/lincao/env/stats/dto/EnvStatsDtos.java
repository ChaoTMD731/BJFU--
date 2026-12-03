package com.bjfu.lincao.env.stats.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 监测统计（F03）：按 region + sensor + metric + source 分序列，每桶给出
 * valid/invalid/expected/missing 与极值；响应带数据覆盖信息。
 */
public final class EnvStatsDtos {

    private EnvStatsDtos() {
    }

    public record Bucket(String bucketAt, String bucketEnd,
                         int validCnt, int invalidCnt, int expectedCnt, int missingCnt,
                         BigDecimal avgValue, BigDecimal minValue, BigDecimal maxValue) {
    }

    public record Series(String regionId, String sensorId, String metricType, String unit,
                         String sourceType, List<Bucket> buckets) {
    }

    public record Coverage(String firstAt, String lastAt, Integer expectedIntervalSec) {
    }

    public record Response(Coverage coverage, List<Series> series) {
    }
}
