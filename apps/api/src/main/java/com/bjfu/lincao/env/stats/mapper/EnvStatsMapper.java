package com.bjfu.lincao.env.stats.mapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;

/**
 * 监测统计仓储：按时间桶聚合，只算 VALID 的均值与极值。
 * 组织范围经 core_region 反查（事实表只有 region_id）。
 */
public interface EnvStatsMapper {

    @DataScope(column = "m.region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            <script>
            SELECT m.region_id   AS regionId,
                   m.sensor_id   AS sensorId,
                   s.metric_type AS metricType,
                   m.source_type AS sourceType,
                   <choose>
                     <when test='bucket == "day"'>
                       DATE_FORMAT(DATE(m.collect_at), '%Y-%m-%dT00:00:00Z') AS bucketAt,
                       DATE_FORMAT(DATE_ADD(DATE(m.collect_at), INTERVAL 1 DAY), '%Y-%m-%dT00:00:00Z') AS bucketEnd
                     </when>
                     <otherwise>
                       DATE_FORMAT(DATE_SUB(m.collect_at, INTERVAL MINUTE(m.collect_at) MINUTE),
                                   '%Y-%m-%dT%H:00:00Z') AS bucketAt,
                       DATE_FORMAT(DATE_ADD(DATE_SUB(m.collect_at, INTERVAL MINUTE(m.collect_at) MINUTE),
                                            INTERVAL 1 HOUR), '%Y-%m-%dT%H:00:00Z') AS bucketEnd
                     </otherwise>
                   </choose>,
                   SUM(CASE WHEN m.data_status = 'VALID'   THEN 1 ELSE 0 END) AS validCnt,
                   SUM(CASE WHEN m.data_status = 'INVALID' THEN 1 ELSE 0 END) AS invalidCnt,
                   ROUND(AVG(CASE WHEN m.data_status = 'VALID' THEN m.metric_value END), 2) AS avgValue,
                   MIN(CASE WHEN m.data_status = 'VALID' THEN m.metric_value END) AS minValue,
                   MAX(CASE WHEN m.data_status = 'VALID' THEN m.metric_value END) AS `maxValue`
              FROM env_monitor_data m
              JOIN core_sensor s ON s.sensor_id = m.sensor_id
             WHERE m.collect_at &gt;= #{from} AND m.collect_at &lt; #{to}
               <if test='regionId != null'> AND m.region_id = #{regionId} </if>
               <if test='sensorId != null'> AND m.sensor_id = #{sensorId} </if>
               <if test='metricType != null and metricType != ""'> AND s.metric_type = #{metricType} </if>
               <if test='sourceType != null and sourceType != ""'> AND m.source_type = #{sourceType} </if>
             GROUP BY regionId, sensorId, metricType, sourceType, bucketAt, bucketEnd
             ORDER BY regionId, sensorId, sourceType, bucketAt
            </script>
            """)
    List<BucketRow> aggregate(@Param("regionId") Long regionId,
                              @Param("sensorId") Long sensorId,
                              @Param("metricType") String metricType,
                              @Param("sourceType") String sourceType,
                              @Param("from") LocalDateTime from,
                              @Param("to") LocalDateTime to,
                              @Param("bucket") String bucket);

    @DataScope(column = "m.region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            <script>
            SELECT DATE_FORMAT(MIN(m.collect_at), '%Y-%m-%dT%H:%i:%sZ') AS firstAt,
                   DATE_FORMAT(MAX(m.collect_at), '%Y-%m-%dT%H:%i:%sZ') AS lastAt
              FROM env_monitor_data m
              JOIN core_sensor s ON s.sensor_id = m.sensor_id
             WHERE m.collect_at &gt;= #{from} AND m.collect_at &lt; #{to}
               <if test='regionId != null'> AND m.region_id = #{regionId} </if>
               <if test='sensorId != null'> AND m.sensor_id = #{sensorId} </if>
               <if test='metricType != null and metricType != ""'> AND s.metric_type = #{metricType} </if>
               <if test='sourceType != null and sourceType != ""'> AND m.source_type = #{sourceType} </if>
            </script>
            """)
    CoverageRow coverage(@Param("regionId") Long regionId,
                         @Param("sensorId") Long sensorId,
                         @Param("metricType") String metricType,
                         @Param("sourceType") String sourceType,
                         @Param("from") LocalDateTime from,
                         @Param("to") LocalDateTime to);

    class BucketRow {
        private String regionId;
        private String sensorId;
        private String metricType;
        private String sourceType;
        private String bucketAt;
        private String bucketEnd;
        private Integer validCnt;
        private Integer invalidCnt;
        private BigDecimal avgValue;
        private BigDecimal minValue;
        private BigDecimal maxValue;

        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getSensorId() { return sensorId; }
        public void setSensorId(String sensorId) { this.sensorId = sensorId; }
        public String getMetricType() { return metricType; }
        public void setMetricType(String metricType) { this.metricType = metricType; }
        public String getSourceType() { return sourceType; }
        public void setSourceType(String sourceType) { this.sourceType = sourceType; }
        public String getBucketAt() { return bucketAt; }
        public void setBucketAt(String bucketAt) { this.bucketAt = bucketAt; }
        public String getBucketEnd() { return bucketEnd; }
        public void setBucketEnd(String bucketEnd) { this.bucketEnd = bucketEnd; }
        public Integer getValidCnt() { return validCnt; }
        public void setValidCnt(Integer validCnt) { this.validCnt = validCnt; }
        public Integer getInvalidCnt() { return invalidCnt; }
        public void setInvalidCnt(Integer invalidCnt) { this.invalidCnt = invalidCnt; }
        public BigDecimal getAvgValue() { return avgValue; }
        public void setAvgValue(BigDecimal avgValue) { this.avgValue = avgValue; }
        public BigDecimal getMinValue() { return minValue; }
        public void setMinValue(BigDecimal minValue) { this.minValue = minValue; }
        public BigDecimal getMaxValue() { return maxValue; }
        public void setMaxValue(BigDecimal maxValue) { this.maxValue = maxValue; }
    }

    class CoverageRow {
        private String firstAt;
        private String lastAt;

        public String getFirstAt() { return firstAt; }
        public void setFirstAt(String firstAt) { this.firstAt = firstAt; }
        public String getLastAt() { return lastAt; }
        public void setLastAt(String lastAt) { this.lastAt = lastAt; }
    }
}
