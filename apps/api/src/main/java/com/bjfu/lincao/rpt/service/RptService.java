package com.bjfu.lincao.rpt.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.rpt.dto.RptDtos;
import com.bjfu.lincao.rpt.mapper.RptReportMapper;
import com.bjfu.lincao.rpt.mapper.RptTemplateMapper;

@Service
public class RptService {

    private static final int MAX_SIZE = 100;

    private final RptTemplateMapper templateMapper;
    private final RptReportMapper reportMapper;

    public RptService(RptTemplateMapper templateMapper, RptReportMapper reportMapper) {
        this.templateMapper = templateMapper;
        this.reportMapper = reportMapper;
    }

    public PageResult<RptDtos.TemplateItem> templates(String statMetric, boolean activeOnly, int page, int size) {
        checkPage(page, size);
        int offset = (page - 1) * size;
        List<RptDtos.TemplateItem> items = templateMapper.findPage(statMetric, activeOnly, size, offset);
        return PageResult.of(items, templateMapper.count(statMetric, activeOnly), page, size);
    }

    public PageResult<RptDtos.ReportItem> reports(String templateId, String from, String to, int page, int size) {
        checkPage(page, size);
        Long tid = parseId(templateId, "templateId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime != null && toTime != null && toTime.isBefore(fromTime)) {
            throw new IllegalArgumentException("to 不能早于 from");
        }
        int offset = (page - 1) * size;
        List<RptDtos.ReportItem> items = reportMapper.findPage(com.bjfu.lincao.common.security.UserContext.require().accountId(), tid, fromTime, toTime, size, offset);
        return PageResult.of(items, reportMapper.count(tid, fromTime, toTime), page, size);
    }

    private void checkPage(int page, int size) {
        if (page < 1) {
            throw new IllegalArgumentException("page 必须 >= 1");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size 必须在 1.." + MAX_SIZE + " 之间");
        }
    }

    private Long parseId(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须是数字字符串");
        }
    }

    private LocalDateTime parseUtc(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw.trim()).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } catch (Exception ex) {
            throw new IllegalArgumentException(name + " 必须是 ISO-8601 时间，例如 2024-01-01T00:00:00Z");
        }
    }
}
