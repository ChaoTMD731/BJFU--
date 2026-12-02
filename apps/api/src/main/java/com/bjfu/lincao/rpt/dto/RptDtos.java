package com.bjfu.lincao.rpt.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * 统计分析域 DTO。ID 字符串化、时间 UTC 带 Z（AGENTS.md §3 规则 4/5）。
 */
public final class RptDtos {

    private RptDtos() {
    }

    public record TemplateItem(String templateId, String templateCode, String templateName,
                               String orgId, String statDimension, String statMetric,
                               String periodType, Boolean isActive) {
    }

    public record ReportItem(String reportId, String templateId, String templateName,
                             String orgId, String periodStart, String periodEnd,
                             String triggerMode, String filePath, Integer rowCount,
                             String reportStatus, Boolean canRead) {
    }
}
