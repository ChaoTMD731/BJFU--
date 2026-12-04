package com.bjfu.lincao.core.geo.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;

/**
 * 地图数据仓储：片区边界与设备目录（含 as-of 坐标与部署）。
 * 组织可见性通过 core_region 反查注入（边界表与设备表本身没有 org_id）。
 */
public interface GeoMapper {

    @DataScope(column = "region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            SELECT region_id        AS regionId,
                   boundary_version AS version,
                   layer            AS layer,
                   boundary_source  AS source,
                   precision_m      AS precisionM,
                   DATE_FORMAT(valid_from, '%Y-%m-%dT%H:%i:%sZ') AS validFrom,
                   DATE_FORMAT(valid_end,  '%Y-%m-%dT%H:%i:%sZ') AS validEnd,
                   geojson          AS geojson
              FROM v_region_boundary_current
             WHERE region_id = #{regionId}
             ORDER BY boundary_version DESC
             LIMIT 1
            """)
    BoundaryRow boundary(@Param("regionId") long regionId);

    @DataScope(column = "d.install_region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            <script>
            SELECT d.device_id          AS deviceId,
                   d.device_name        AS deviceName,
                   d.device_type        AS deviceType,
                   d.install_region_id  AS regionId,
                   dep.region_id        AS deployedRegionId,
                   dg.region_name       AS deployedRegionName,
                   dep.deploy_id        AS deploymentId,
                   DATE_FORMAT(dep.start_at, '%Y-%m-%dT%H:%i:%sZ') AS startAt,
                   DATE_FORMAT(dep.end_at,   '%Y-%m-%dT%H:%i:%sZ') AS endAt,
                   l.longitude          AS longitude,
                   l.latitude           AS latitude,
                   COALESCE(l.coordinate_source, 'UNKNOWN') AS coordinateSource,
                   l.precision_m        AS precisionM,
                   CASE WHEN d.model LIKE '%虚拟%' OR d.model = 'ERA5-Land' OR d.model = 'DEMO-SIM'
                        THEN 1 ELSE 0 END AS `virtual`,
                   s.sensor_id          AS sensorId,
                   s.sensor_code        AS sensorCode,
                   s.metric_type        AS metricType,
                   s.range_min          AS rangeMin,
                   s.range_max          AS rangeMax
              FROM core_device d
              LEFT JOIN core_device_deployment dep
                     ON dep.device_id = d.device_id
                    AND dep.start_at &lt;= COALESCE(#{asOf}, UTC_TIMESTAMP())
                    AND (dep.end_at IS NULL OR dep.end_at &gt; COALESCE(#{asOf}, UTC_TIMESTAMP()))
              LEFT JOIN core_region dg ON dg.region_id = dep.region_id
              LEFT JOIN core_device_location l
                     ON l.device_id = d.device_id
                    AND l.valid_from &lt;= COALESCE(#{asOf}, UTC_TIMESTAMP())
                    AND (l.valid_end IS NULL OR l.valid_end &gt; COALESCE(#{asOf}, UTC_TIMESTAMP()))
              LEFT JOIN core_sensor s ON s.device_id = d.device_id
             WHERE d.is_active = 1
               <if test='regionId != null'> AND d.install_region_id = #{regionId} </if>
               <if test='deviceType != null and deviceType != ""'> AND d.device_type = #{deviceType} </if>
               <if test='sensorId != null'> AND s.sensor_id = #{sensorId} </if>
             ORDER BY d.device_id
            </script>
            """)
    List<DeviceRow> devices(@Param("regionId") Long regionId,
                            @Param("deviceType") String deviceType,
                            @Param("sensorId") Long sensorId,
                            @Param("asOf") LocalDateTime asOf);

    class BoundaryRow {
        private String regionId;
        private String version;
        private String layer;
        private String source;
        private java.math.BigDecimal precisionM;
        private String validFrom;
        private String validEnd;
        private String geojson;

        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getVersion() { return version; }
        public void setVersion(String version) { this.version = version; }
        public String getLayer() { return layer; }
        public void setLayer(String layer) { this.layer = layer; }
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
        public java.math.BigDecimal getPrecisionM() { return precisionM; }
        public void setPrecisionM(java.math.BigDecimal precisionM) { this.precisionM = precisionM; }
        public String getValidFrom() { return validFrom; }
        public void setValidFrom(String validFrom) { this.validFrom = validFrom; }
        public String getValidEnd() { return validEnd; }
        public void setValidEnd(String validEnd) { this.validEnd = validEnd; }
        public String getGeojson() { return geojson; }
        public void setGeojson(String geojson) { this.geojson = geojson; }
    }

    class DeviceRow {
        private String deviceId;
        private String deviceName;
        private String deviceType;
        private String regionId;
        private String deployedRegionId;
        private String deployedRegionName;
        private String deploymentId;
        private String startAt;
        private String endAt;
        private java.math.BigDecimal longitude;
        private java.math.BigDecimal latitude;
        private String coordinateSource;
        private java.math.BigDecimal precisionM;
        private Boolean virtual;
        private String sensorId;
        private String sensorCode;
        private String metricType;
        private java.math.BigDecimal rangeMin;
        private java.math.BigDecimal rangeMax;

        public String getDeviceId() { return deviceId; }
        public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
        public String getDeviceName() { return deviceName; }
        public void setDeviceName(String deviceName) { this.deviceName = deviceName; }
        public String getDeviceType() { return deviceType; }
        public void setDeviceType(String deviceType) { this.deviceType = deviceType; }
        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getDeployedRegionId() { return deployedRegionId; }
        public void setDeployedRegionId(String deployedRegionId) { this.deployedRegionId = deployedRegionId; }
        public String getDeployedRegionName() { return deployedRegionName; }
        public void setDeployedRegionName(String deployedRegionName) { this.deployedRegionName = deployedRegionName; }
        public String getDeploymentId() { return deploymentId; }
        public void setDeploymentId(String deploymentId) { this.deploymentId = deploymentId; }
        public String getStartAt() { return startAt; }
        public void setStartAt(String startAt) { this.startAt = startAt; }
        public String getEndAt() { return endAt; }
        public void setEndAt(String endAt) { this.endAt = endAt; }
        public java.math.BigDecimal getLongitude() { return longitude; }
        public void setLongitude(java.math.BigDecimal longitude) { this.longitude = longitude; }
        public java.math.BigDecimal getLatitude() { return latitude; }
        public void setLatitude(java.math.BigDecimal latitude) { this.latitude = latitude; }
        public String getCoordinateSource() { return coordinateSource; }
        public void setCoordinateSource(String coordinateSource) { this.coordinateSource = coordinateSource; }
        public java.math.BigDecimal getPrecisionM() { return precisionM; }
        public void setPrecisionM(java.math.BigDecimal precisionM) { this.precisionM = precisionM; }
        public Boolean getVirtual() { return virtual; }
        public void setVirtual(Boolean virtual) { this.virtual = virtual; }
        public String getSensorId() { return sensorId; }
        public void setSensorId(String sensorId) { this.sensorId = sensorId; }
        public String getSensorCode() { return sensorCode; }
        public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
        public String getMetricType() { return metricType; }
        public void setMetricType(String metricType) { this.metricType = metricType; }
        public java.math.BigDecimal getRangeMin() { return rangeMin; }
        public void setRangeMin(java.math.BigDecimal rangeMin) { this.rangeMin = rangeMin; }
        public java.math.BigDecimal getRangeMax() { return rangeMax; }
        public void setRangeMax(java.math.BigDecimal rangeMax) { this.rangeMax = rangeMax; }
    }
}
