package com.bjfu.lincao.warn.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.warn.dto.WarnDtos;
import com.bjfu.lincao.warn.service.WarnService;

/**
 * 灾害预警只读接口（P1）：规则、记录、详情、通知回执。
 * 组织范围由 @DataScope 在 SQL 层过滤；跨组织与不存在同返回 404。
 */
@RestController
@RequestMapping("/api/v1/warn")
public class WarnController {

    private final WarnService service;

    public WarnController(WarnService service) {
        this.service = service;
    }

    @GetMapping("/rules")
    public PageResult<WarnDtos.RuleItem> rules(
            @RequestParam(required = false) String hazardType,
            @RequestParam(name = "isActive", defaultValue = "false") boolean isActive,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.rules(hazardType, isActive, page, size);
    }

    @GetMapping("/records")
    public PageResult<WarnDtos.RecordItem> records(
            @RequestParam(required = false) String regionId,
            @RequestParam(required = false) String handleStatus,
            @RequestParam(required = false) String warnLevel,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.records(regionId, handleStatus, warnLevel, from, to, page, size);
    }

    @GetMapping("/records/{warnId}")
    public WarnDtos.RecordDetail detail(@PathVariable String warnId) {
        return service.detail(warnId);
    }

    @org.springframework.web.bind.annotation.PatchMapping("/records/{warnId}/handle")
    public WarnDtos.RecordDetail handle(@PathVariable String warnId,
                                        @org.springframework.web.bind.annotation.RequestBody WarnDtos.HandleRequest request,
                                        @org.springframework.web.bind.annotation.RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.handle(warnId, request, key);
    }

    @GetMapping("/records/{warnId}/notifications")
    public WarnDtos.NotificationList notifications(@PathVariable String warnId) {
        return service.notifications(warnId);
    }
}
