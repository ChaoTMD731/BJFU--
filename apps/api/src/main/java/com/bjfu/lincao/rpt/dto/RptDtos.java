package com.bjfu.lincao.rpt.dto;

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

    /**
     * 报表记录。后三个字段是"按钮状态"的权威来源（契约 §10.3）：
     * canRead = 可读正文；canDownload = 可下载；fileState = 归档状态。
     * 前端只据此渲染按钮，后端下载接口仍独立校验（前端不是安全边界）。
     */
    public record ReportItem(String reportId, String templateId, String templateName,
                             String orgId, String periodStart, String periodEnd,
                             String triggerMode, String filePath, Integer rowCount,
                             String reportStatus, Boolean canRead, Boolean canDownload,
                             String fileState, String generatedAt) {
    }
}
