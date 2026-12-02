package com.bjfu.lincao.rpt.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.rpt.dto.RptDtos;
import com.bjfu.lincao.rpt.service.RptService;

@RestController
@RequestMapping("/api/v1/rpt")
public class RptController {

    private final RptService rptService;

    public RptController(RptService rptService) {
        this.rptService = rptService;
    }

    /** 报表模板列表（按组织范围过滤，可只取启用的）。 */
    @GetMapping("/templates")
    public PageResult<RptDtos.TemplateItem> templates(
            @RequestParam(required = false) String statMetric,
            @RequestParam(defaultValue = "true") boolean activeOnly,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return rptService.templates(statMetric, activeOnly, page, size);
    }

    /** 报表生成记录（按模板与周期过滤，周期为半开区间 [from, to)）。 */
    @GetMapping("/reports")
    public PageResult<RptDtos.ReportItem> reports(
            @RequestParam(required = false) String templateId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return rptService.reports(templateId, from, to, page, size);
    }
}
