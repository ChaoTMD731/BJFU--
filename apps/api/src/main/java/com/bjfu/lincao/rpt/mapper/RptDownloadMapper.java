package com.bjfu.lincao.rpt.mapper;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;

/**
 * 报表下载闸门：一次查询拿到"可见 + 授权 + 状态 + 文件"判定所需的全部字段。
 * 组织可见性由 @DataScope 注入（越权与不存在同返回 null）。
 */
public interface RptDownloadMapper {

    @DataScope(column = "r.org_id")
    @Select("""
            SELECT r.report_id            AS reportId,
                   r.org_id               AS orgId,
                   r.report_status        AS reportStatus,
                   r.file_path            AS filePath,
                   r.period_start         AS periodStart,
                   r.period_end           AS periodEnd,
                   t.template_code        AS templateCode,
                   EXISTS (SELECT 1 FROM v_rpt_template_reader v
                            WHERE v.template_id = r.template_id
                              AND v.account_id  = #{accountId})                AS readable,
                   EXISTS (SELECT 1 FROM rpt_template_grant g
                             JOIN platform_role ro ON ro.role_code = g.role_code
                             JOIN platform_account_role ar ON ar.role_id = ro.role_id
                            WHERE g.template_id = r.template_id
                              AND ar.account_id = #{accountId}
                              AND g.can_download = 1)                          AS downloadable
              FROM rpt_report r
              JOIN rpt_report_template t ON t.template_id = r.template_id
             WHERE r.report_id = #{reportId}
            """)
    Gate gate(@Param("reportId") long reportId, @Param("accountId") long accountId);

    /** 闸门查询结果。 */
    class Gate {
        private Long reportId;
        private Long orgId;
        private String reportStatus;
        private String filePath;
        private LocalDateTime periodStart;
        private LocalDateTime periodEnd;
        private String templateCode;
        private Boolean readable;
        private Boolean downloadable;

        public Long getReportId() { return reportId; }
        public void setReportId(Long reportId) { this.reportId = reportId; }
        public Long getOrgId() { return orgId; }
        public void setOrgId(Long orgId) { this.orgId = orgId; }
        public String getReportStatus() { return reportStatus; }
        public void setReportStatus(String reportStatus) { this.reportStatus = reportStatus; }
        public String getFilePath() { return filePath; }
        public void setFilePath(String filePath) { this.filePath = filePath; }
        public LocalDateTime getPeriodStart() { return periodStart; }
        public void setPeriodStart(LocalDateTime periodStart) { this.periodStart = periodStart; }
        public LocalDateTime getPeriodEnd() { return periodEnd; }
        public void setPeriodEnd(LocalDateTime periodEnd) { this.periodEnd = periodEnd; }
        public String getTemplateCode() { return templateCode; }
        public void setTemplateCode(String templateCode) { this.templateCode = templateCode; }
        public Boolean getReadable() { return readable; }
        public void setReadable(Boolean readable) { this.readable = readable; }
        public Boolean getDownloadable() { return downloadable; }
        public void setDownloadable(Boolean downloadable) { this.downloadable = downloadable; }
    }
}
