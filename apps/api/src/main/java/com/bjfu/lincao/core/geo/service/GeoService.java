package com.bjfu.lincao.core.geo.service;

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
import com.bjfu.lincao.core.geo.dto.GeoDtos;
import com.bjfu.lincao.core.geo.mapper.GeoMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class GeoService {

    private final GeoMapper geoMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeoService(GeoMapper geoMapper) {
        this.geoMapper = geoMapper;
    }

    public GeoDtos.Boundary boundary(String regionIdText) {
        long regionId = parseId(regionIdText);
        GeoMapper.BoundaryRow row = geoMapper.boundary(regionId);
        if (row == null) {
            // 不在可见范围或确实没有边界：统一 404，避免枚举
            throw new BusinessException(HttpStatus.NOT_FOUND, "CORE_0404", "该片区没有可用边界");
        }
        return new GeoDtos.Boundary(row.getRegionId(), row.getVersion(), row.getLayer(), row.getSource(),
                row.getPrecisionM(), row.getValidFrom(), row.getValidEnd(),
                toFeature(row, parseGeoJson(row.getGeojson())));
    }

    public List<GeoDtos.Device> devices(String regionId, String sensorId, String deviceType, String asOf) {
        Long rid = parseNullableId(regionId, "regionId");
        Long sid = parseNullableId(sensorId, "sensorId");
        LocalDateTime at = parseUtc(asOf);
        List<GeoMapper.DeviceRow> rows = geoMapper.devices(rid, emptyToNull(deviceType), sid, at);

        // 一台设备最多一个传感器：按 deviceId 聚合（用 LinkedHashMap 保持排序）
        Map<String, GeoTmp> grouped = new LinkedHashMap<>();
        for (GeoMapper.DeviceRow row : rows) {
            GeoTmp item = grouped.computeIfAbsent(row.getDeviceId(), id -> new GeoTmp(row));
            if (row.getSensorId() != null) {
                item.sensors.add(new GeoDtos.Sensor(row.getSensorId(), row.getSensorCode(),
                        row.getMetricType(), unitOf(row.getMetricType()),
                        row.getRangeMin(), row.getRangeMax()));
            }
        }
        List<GeoDtos.Device> result = new ArrayList<>(grouped.size());
        for (GeoTmp item : grouped.values()) {
            result.add(item.toDto());
        }
        return result;
    }

    /** 组装标准 GeoJSON Feature：geometry + properties（契约要求 Feature，不是裸 geometry）。 */
    private JsonNode toFeature(GeoMapper.BoundaryRow row, JsonNode geometry) {
        if (geometry == null) {
            return null;
        }
        com.fasterxml.jackson.databind.node.ObjectNode feature = objectMapper.createObjectNode();
        feature.put("type", "Feature");
        feature.set("geometry", geometry);
        com.fasterxml.jackson.databind.node.ObjectNode props = feature.putObject("properties");
        props.put("regionId", row.getRegionId());
        props.put("version", row.getVersion());
        props.put("layer", row.getLayer());
        props.put("source", row.getSource());
        if (row.getPrecisionM() != null) {
            props.put("precisionM", row.getPrecisionM());
        }
        props.put("validFrom", row.getValidFrom());
        if (row.getValidEnd() != null) {
            props.put("validEnd", row.getValidEnd());
        }
        return feature;
    }

    /** 把 ST_AsGeoJSON 的文本解析为 JSON 对象。 */
    private JsonNode parseGeoJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            return null;
        }
    }

    /** 单位由指标类型决定，前端不要自行猜测。 */
    public static String unitOf(String metricType) {
        if (metricType == null) {
            return null;
        }
        return switch (metricType) {
            case "TEMP" -> "℃";
            case "HUMIDITY" -> "%";
            case "SOIL" -> "m³/m³";
            case "IMAGE" -> "张";
            default -> null;
        };
    }

    private static final class GeoTmp {
        private final GeoMapper.DeviceRow row;
        private final List<GeoDtos.Sensor> sensors = new ArrayList<>();

        private GeoTmp(GeoMapper.DeviceRow row) {
            this.row = row;
        }

        private GeoDtos.Device toDto() {
            return new GeoDtos.Device(row.getDeviceId(), row.getDeviceName(), row.getDeviceType(),
                    row.getRegionId(), row.getDeployedRegionId(), row.getDeployedRegionName(),
                    row.getDeploymentId(), row.getStartAt(), row.getEndAt(),
                    row.getLongitude(), row.getLatitude(), row.getCoordinateSource(),
                    row.getPrecisionM(), Boolean.TRUE.equals(row.getVirtual()), List.copyOf(sensors));
        }
    }

    private long parseId(String raw) {
        try {
            return Long.parseLong(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ex) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "CORE_0404", "该片区没有可用边界");
        }
    }

    private Long parseNullableId(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须是数字字符串");
        }
    }

    private LocalDateTime parseUtc(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (Exception ex) {
            throw new IllegalArgumentException("asOf 必须是 ISO-8601 时间，例如 2026-12-01T00:00:00Z");
        }
    }

    private String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
