package com.bjfu.lincao.core.geo.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 地图所需的两个 DTO：片区边界与设备目录。ID 一律字符串，时间 UTC 带 Z。
 */
public final class GeoDtos {

    private GeoDtos() {
    }

    /** 片区边界：geojson 为标准 GeoJSON Feature 字符串（坐标顺序 经度,纬度）。 */
    public record Boundary(String regionId, String version, String layer, String source,
                           BigDecimal precisionM, String validFrom, String validEnd, JsonNode geojson) {
    }

    public record Sensor(String sensorId, String sensorCode, String metricType, String unit,
                         BigDecimal rangeMin, BigDecimal rangeMax) {
    }

    /**
     * 设备目录项。
     * regionId = 设备当前归属片区（install_region_id，语义保持不变）；
     * deployedRegionId/Name = asOf 时刻生效部署所属片区（时态字段，回答"当时在哪个区"）。
     */
    public record Device(String deviceId, String deviceName, String deviceType, String regionId,
                         String deployedRegionId, String deployedRegionName,
                         String deploymentId, String startAt, String endAt,
                         BigDecimal longitude, BigDecimal latitude,
                         String coordinateSource, BigDecimal precisionM, Boolean virtual,
                         List<Sensor> sensors) {
    }
}
