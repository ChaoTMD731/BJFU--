package com.bjfu.lincao.env.monitor;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;

@RestController
@RequestMapping("/api/v1/env/monitor-data")
public class MonitorDataController {

    private final MonitorDataService monitorDataService;

    public MonitorDataController(MonitorDataService monitorDataService) {
        this.monitorDataService = monitorDataService;
    }

    /**
     * 查询监测数据，按采集时间倒序分页。
     * 参数均可选：sensorId / regionId / from / to（ISO-8601，半开区间 [from, to)）。
     */
    @GetMapping
    public PageResult<MonitorData> list(
            @RequestParam(required = false) String sensorId,
            @RequestParam(required = false) String regionId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return monitorDataService.list(sensorId, regionId, from, to, page, size);
    }
}
