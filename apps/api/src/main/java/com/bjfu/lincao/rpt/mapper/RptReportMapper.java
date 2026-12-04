package com.bjfu.lincao.rpt.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.rpt.dto.RptDtos;

/**
 * 报表生成记录仓储：唯一 SQL 出口；按组织子树过滤。
 * 时间区间半开 [from, to)。
 *
 * 授权标记（readable / downloadable）在这里算，避免服务层再查一次：
 * - readable      = 该账号对模板有"读"授权（V051 的 v_rpt_template_reader）
 * - downloadable  = 该账号对模板有 can_download=1 的授权
 * 文件是否可用无法在 SQL 里判断，由服务层补 fileState。
 */
public interface RptReportMapper {

    @DataScope(column = "r.org_id")
    @Select("<script>"
            + "SELECT r.report_id, r.template_id, t.template_name, r.org_id, "
            + "DATE_FORMAT(r.period_start, '%Y-%m-%dT%H:%i:%sZ') AS period_start, "
            + "DATE_FORMAT(r.period_end,   '%Y-%m-%dT%H:%i:%sZ') AS period_end, "
            + "DATE_FORMAT(r.generated_at, '%Y-%m-%dT%H:%i:%sZ') AS generated_at, "
            + "r.trigger_mode, r.file_path, r.row_count, r.report_status, "
            + "EXISTS (SELECT 1 FROM v_rpt_template_reader v "
            + "         WHERE v.template_id = r.template_id AND v.account_id = #{accountId}) AS readable, "
            + "EXISTS (SELECT 1 FROM rpt_template_grant g "
            + "          JOIN platform_role ro ON ro.role_code = g.role_code "
            + "          JOIN platform_account_role ar ON ar.role_id = ro.role_id "
            + "         WHERE g.template_id = r.template_id AND ar.account_id = #{accountId} "
            + "           AND g.can_download = 1) AS downloadable "
            + "FROM rpt_report r JOIN rpt_report_template t ON t.template_id = r.template_id "
            + "<where>"
            + "<if test='templateId != null'> AND r.template_id = #{templateId} </if>"
            + "<if test='from != null'> AND r.period_start &gt;= #{from} </if>"
            + "<if test='to != null'> AND r.period_end &lt;= #{to} </if>"
            + "</where>"
            + "ORDER BY r.generated_at DESC LIMIT #{size} OFFSET #{offset}"
            + "</script>")
    List<ReportRow> findPage(@Param("templateId") Long templateId,
                             @Param("from") LocalDateTime from,
                             @Param("to") LocalDateTime to,
                             @Param("accountId") long accountId,
                             @Param("size") int size,
                             @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("<script>"
            + "SELECT COUNT(*) FROM rpt_report "
            + "<where>"
            + "<if test='templateId != null'> AND template_id = #{templateId} </if>"
            + "<if test='from != null'> AND period_start &gt;= #{from} </if>"
            + "<if test='to != null'> AND period_end &lt;= #{to} </if>"
            + "</where>"
            + "</script>")
    long count(@Param("templateId") Long templateId,
               @Param("from") LocalDateTime from,
               @Param("to") LocalDateTime to);

    /** 查询行：包含原始授权标记，由服务层换算成对外字段。 */
    class ReportRow {
        private String reportId;
        private String templateId;
        private String templateName;
        private String orgId;
        private String periodStart;
        private String periodEnd;
        private String generatedAt;
        private String triggerMode;
        private String filePath;
        private Integer rowCount;
        private String reportStatus;
        private Boolean readable;
        private Boolean downloadable;

        public String getReportId() { return reportId; }
        public void setReportId(String reportId) { this.reportId = reportId; }
        public String getTemplateId() { return templateId; }
        public void setTemplateId(String templateId) { this.templateId = templateId; }
        public String getTemplateName() { return templateName; }
        public void setTemplateName(String templateName) { this.templateName = templateName; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public String getPeriodStart() { return periodStart; }
        public void setPeriodStart(String periodStart) { this.periodStart = periodStart; }
        public String getPeriodEnd() { return periodEnd; }
        public void setPeriodEnd(String periodEnd) { this.periodEnd = periodEnd; }
        public String getGeneratedAt() { return generatedAt; }
        public void setGeneratedAt(String generatedAt) { this.generatedAt = generatedAt; }
        public String getTriggerMode() { return triggerMode; }
        public void setTriggerMode(String triggerMode) { this.triggerMode = triggerMode; }
        public String getFilePath() { return filePath; }
        public void setFilePath(String filePath) { this.filePath = filePath; }
        public Integer getRowCount() { return rowCount; }
        public void setRowCount(Integer rowCount) { this.rowCount = rowCount; }
        public String getReportStatus() { return reportStatus; }
        public void setReportStatus(String reportStatus) { this.reportStatus = reportStatus; }
        public Boolean getReadable() { return readable; }
        public void setReadable(Boolean readable) { this.readable = readable; }
        public Boolean getDownloadable() { return downloadable; }
        public void setDownloadable(Boolean downloadable) { this.downloadable = downloadable; }
    }
}
