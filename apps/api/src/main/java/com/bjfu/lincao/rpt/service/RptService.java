package com.bjfu.lincao.rpt.service;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.rpt.dto.RptDtos;
import com.bjfu.lincao.rpt.mapper.RptReportMapper;
import com.bjfu.lincao.rpt.mapper.RptTemplateMapper;

@Service
public class RptService {

    private static final int MAX_SIZE = 100;

    private final RptTemplateMapper templateMapper;
    private final RptReportMapper reportMapper;
    private final Path archive;

    public RptService(RptTemplateMapper templateMapper, RptReportMapper reportMapper,
                      @Value("${lincao.reports.directory:data/reports}") String directory) {
        this.templateMapper = templateMapper;
        this.reportMapper = reportMapper;
        this.archive = Path.of(directory).toAbsolutePath().normalize();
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
        long accountId = Long.parseLong(UserContext.require().accountId());
        List<RptReportMapper.ReportRow> rows = reportMapper.findPage(tid, fromTime, toTime, accountId, size, offset);
        List<RptDtos.ReportItem> items = new ArrayList<>(rows.size());
        for (RptReportMapper.ReportRow row : rows) {
            // 状态：GENERATED 才可能可下载/可读；EXPIRED 明确过期；其余视为未生成
            String state = fileState(row);
            boolean canRead = Boolean.TRUE.equals(row.getReadable()) && "GENERATED".equals(row.getReportStatus());
            boolean canDownload = Boolean.TRUE.equals(row.getDownloadable())
                    && "GENERATED".equals(row.getReportStatus())
                    && "ARCHIVED".equals(state);
            items.add(new RptDtos.ReportItem(
                    row.getReportId(), row.getTemplateId(), row.getTemplateName(), row.getOrgId(),
                    row.getPeriodStart(), row.getPeriodEnd(), row.getTriggerMode(), row.getFilePath(),
                    row.getRowCount(), row.getReportStatus(), canRead, canDownload, state,
                    row.getGeneratedAt()));
        }
        return PageResult.of(items, reportMapper.count(tid, fromTime, toTime), page, size);
    }

    /** 归档状态：EXPIRED / NONE（未生成） / ARCHIVED（文件可用） / MISSING（文件缺失）。 */
    private String fileState(RptReportMapper.ReportRow row) {
        String status = row.getReportStatus();
        if ("EXPIRED".equals(status)) {
            return "EXPIRED";
        }
        if (!"GENERATED".equals(status)) {
            return "NONE";
        }
        String filePath = row.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            return "MISSING";
        }
        Path file = archive.resolve(Path.of(filePath).getFileName()).normalize();
        if (!file.startsWith(archive) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return "MISSING";
        }
        try {
            return Files.size(file) > 0 ? "ARCHIVED" : "MISSING";
        } catch (Exception ex) {
            return "MISSING";
        }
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
