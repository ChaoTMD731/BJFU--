package com.bjfu.lincao.core.geo.web;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.core.geo.dto.GeoDtos;
import com.bjfu.lincao.core.geo.service.GeoService;

/**
 * 地图数据接口（F01 / F02）。组织范围由 @DataScope 在 SQL 层过滤。
 */
@RestController
@RequestMapping("/api/v1/core")
public class GeoController {

    private final GeoService geoService;

    public GeoController(GeoService geoService) {
        this.geoService = geoService;
    }

    /** 片区边界：标准 GeoJSON Feature，坐标顺序（经度,纬度）。 */
    @GetMapping("/regions/{regionId}/boundary")
    public GeoDtos.Boundary boundary(@PathVariable String regionId) {
        return geoService.boundary(regionId);
    }

    /** 设备目录：含 as-of 部署区间、坐标（可双空）、坐标来源与传感器单位。 */
    @GetMapping("/devices")
    public List<GeoDtos.Device> devices(
            @RequestParam(required = false) String regionId,
            @RequestParam(required = false) String sensorId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String asOf) {
        return geoService.devices(regionId, sensorId, type, asOf);
    }
}
