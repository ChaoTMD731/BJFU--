package com.bjfu.lincao.env.stats.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.env.stats.dto.EnvStatsDtos;
import com.bjfu.lincao.env.stats.service.EnvStatsService;

/**
 * 监测统计接口（F03）。时间区间为半开区间 [from, to)，时间一律 UTC。
 */
@RestController
@RequestMapping("/api/v1/env")
public class EnvStatsController {

    private final EnvStatsService service;

    public EnvStatsController(EnvStatsService service) {
        this.service = service;
    }

    @GetMapping("/statistics")
    public EnvStatsDtos.Response statistics(
            @RequestParam(required = false) String regionId,
            @RequestParam(required = false) String sensorId,
            @RequestParam(required = false) String metricType,
            @RequestParam(required = false) String sourceType,
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(defaultValue = "hour") String bucket) {
        return service.statistics(regionId, sensorId, metricType, sourceType, from, to, bucket);
    }
}
