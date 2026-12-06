package com.bjfu.lincao.warn.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.warn.dto.PublicReportDtos;
import com.bjfu.lincao.warn.service.PublicReportService;

/**
 * 公众异常反馈（契约：/api/v1/warn/public-reports）。
 * POST 提交（公众）；GET 待核实队列（数据管理员）；PATCH 核实（数据管理员）。
 */
@RestController
@RequestMapping("/api/v1/warn/public-reports")
public class PublicReportController {

    private final PublicReportService service;

    public PublicReportController(PublicReportService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PublicReportDtos.Item> submit(@RequestBody PublicReportDtos.SubmitRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.submit(request));
    }

    @GetMapping
    public PageResult<PublicReportDtos.Item> list(
            @RequestParam(required = false) String reportStatus,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String reportType,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(reportStatus != null ? reportStatus : status, reportType, page, size);
    }

    @GetMapping("/{reportId}")
    public PublicReportDtos.Item detail(@PathVariable String reportId) {
        return service.detail(reportId);
    }

    @PatchMapping("/{reportId}/review")
    public PublicReportDtos.Item review(@PathVariable String reportId,
                                        @RequestBody PublicReportDtos.ReviewRequest request) {
        return service.review(reportId, request);
    }
}
