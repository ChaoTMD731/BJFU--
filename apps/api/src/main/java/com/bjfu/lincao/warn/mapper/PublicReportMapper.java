package com.bjfu.lincao.warn.mapper;

import java.math.BigDecimal;
import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.bjfu.lincao.common.datascope.DataScope;

/**
 * 公众异常反馈仓储。队列与审阅按组织范围过滤（@DataScope），
 * 提交写入的 org_id 由片区归属或提交人组织确定。
 */
public interface PublicReportMapper {

    @Insert("""
            INSERT INTO public_report
              (report_id, report_code, org_id, submitted_account_id, reporter_name, reporter_phone,
               region_id, longitude, latitude, report_type, description, report_status)
            VALUES
              (#{reportId}, #{reportCode}, #{orgId}, #{submittedAccountId}, #{reporterName}, #{reporterPhone},
               #{regionId}, #{longitude}, #{latitude}, #{reportType}, #{description}, 'PENDING')
            """)
    int insert(@Param("reportId") long reportId, @Param("reportCode") String reportCode,
               @Param("orgId") long orgId, @Param("submittedAccountId") long submittedAccountId,
               @Param("reporterName") String reporterName,
               @Param("reporterPhone") String reporterPhone, @Param("regionId") Long regionId,
               @Param("longitude") BigDecimal longitude, @Param("latitude") BigDecimal latitude,
               @Param("reportType") String reportType, @Param("description") String description);

    /**
     * 原子取号：单条语句完成"建行/自增 + 记录本连接最后值"，
     * 避免并发下"先 +1 再 SELECT"读到同一个号（E108）。
     * 必须与 SELECT LAST_INSERT_ID() 在同一事务/连接内使用。
     */
    @Update("""
            INSERT INTO sys_sequence (seq_name, next_val) VALUES ('PUB', LAST_INSERT_ID(1))
            ON DUPLICATE KEY UPDATE next_val = LAST_INSERT_ID(next_val + 1)
            """)
    int bumpPubSequence();

    @Select("SELECT LAST_INSERT_ID()")
    Long pubSequence();

    @Select("SELECT org_id FROM core_region WHERE region_id = #{regionId}")
    Long regionOrg(@Param("regionId") long regionId);

    @DataScope(column = "p.org_id")
    @Select("""
            <script>
            SELECT p.report_id AS reportId, p.report_code AS reportCode, p.org_id AS orgId,
                   p.submitted_account_id AS submittedAccountId,
                   p.reporter_name AS reporterName, p.reporter_phone AS reporterPhone,
                   p.region_id AS regionId, g.region_name AS regionName,
                   p.longitude AS longitude, p.latitude AS latitude,
                   p.report_type AS reportType, p.description AS description,
                   p.report_status AS reportStatus, p.converted_warn_id AS convertedWarnId,
                   p.reviewed_by AS reviewedBy, rp.person_name AS reviewedByName,
                   DATE_FORMAT(p.reviewed_at, '%Y-%m-%dT%H:%i:%sZ') AS reviewedAt,
                   p.review_note AS reviewNote,
                   DATE_FORMAT(p.created_at, '%Y-%m-%dT%H:%i:%sZ') AS createdAt
              FROM public_report p
              LEFT JOIN core_region g ON g.region_id = p.region_id
              LEFT JOIN core_person rp ON rp.person_id = p.reviewed_by
             <where>
               <if test='status != null and status != ""'> AND p.report_status = #{status} </if>
               <if test='reportType != null and reportType != ""'> AND p.report_type = #{reportType} </if>
             </where>
             ORDER BY p.created_at DESC, p.report_id DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<Row> page(@Param("status") String status, @Param("reportType") String reportType,
                   @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("""
            <script>
            SELECT COUNT(*) FROM public_report
             <where>
               <if test='status != null and status != ""'> AND report_status = #{status} </if>
               <if test='reportType != null and reportType != ""'> AND report_type = #{reportType} </if>
             </where>
            </script>
            """)
    long count(@Param("status") String status, @Param("reportType") String reportType);

    @DataScope(column = "p.org_id")
    @Select("""
            SELECT p.report_id AS reportId, p.report_code AS reportCode, p.org_id AS orgId,
                   p.submitted_account_id AS submittedAccountId,
                   p.reporter_name AS reporterName, p.reporter_phone AS reporterPhone,
                   p.region_id AS regionId, g.region_name AS regionName,
                   p.longitude AS longitude, p.latitude AS latitude,
                   p.report_type AS reportType, p.description AS description,
                   p.report_status AS reportStatus, p.converted_warn_id AS convertedWarnId,
                   p.reviewed_by AS reviewedBy, rp.person_name AS reviewedByName,
                   DATE_FORMAT(p.reviewed_at, '%Y-%m-%dT%H:%i:%sZ') AS reviewedAt,
                   p.review_note AS reviewNote,
                   DATE_FORMAT(p.created_at, '%Y-%m-%dT%H:%i:%sZ') AS createdAt
              FROM public_report p
              LEFT JOIN core_region g ON g.region_id = p.region_id
              LEFT JOIN core_person rp ON rp.person_id = p.reviewed_by
             WHERE p.report_id = #{reportId}
            """)
    Row detail(@Param("reportId") long reportId);

    /** 条件更新：仅 PENDING 可核实，天然防并发重复决策。 */
    @Update("""
            UPDATE public_report
               SET report_status = #{status}, reviewed_by = #{reviewedBy},
                   reviewed_at = UTC_TIMESTAMP(), review_note = #{note}
             WHERE report_id = #{reportId} AND report_status = 'PENDING'
            """)
    int review(@Param("reportId") long reportId, @Param("status") String status,
               @Param("reviewedBy") long reviewedBy, @Param("note") String note);

    class Row {
        private String reportId;
        private String reportCode;
        private String orgId;
        private String submittedAccountId;
        private String reporterName;
        private String reporterPhone;
        private String regionId;
        private String regionName;
        private BigDecimal longitude;
        private BigDecimal latitude;
        private String reportType;
        private String description;
        private String reportStatus;
        private String convertedWarnId;
        private String reviewedBy;
        private String reviewedByName;
        private String reviewedAt;
        private String reviewNote;
        private String createdAt;

        public String getReportId() { return reportId; }
        public void setReportId(String reportId) { this.reportId = reportId; }
        public String getReportCode() { return reportCode; }
        public void setReportCode(String reportCode) { this.reportCode = reportCode; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public String getSubmittedAccountId() { return submittedAccountId; }
        public void setSubmittedAccountId(String submittedAccountId) { this.submittedAccountId = submittedAccountId; }
        public String getReporterName() { return reporterName; }
        public void setReporterName(String reporterName) { this.reporterName = reporterName; }
        public String getReporterPhone() { return reporterPhone; }
        public void setReporterPhone(String reporterPhone) { this.reporterPhone = reporterPhone; }
        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getRegionName() { return regionName; }
        public void setRegionName(String regionName) { this.regionName = regionName; }
        public BigDecimal getLongitude() { return longitude; }
        public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
        public BigDecimal getLatitude() { return latitude; }
        public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
        public String getReportType() { return reportType; }
        public void setReportType(String reportType) { this.reportType = reportType; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getReportStatus() { return reportStatus; }
        public void setReportStatus(String reportStatus) { this.reportStatus = reportStatus; }
        public String getConvertedWarnId() { return convertedWarnId; }
        public void setConvertedWarnId(String convertedWarnId) { this.convertedWarnId = convertedWarnId; }
        public String getReviewedBy() { return reviewedBy; }
        public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
        public String getReviewedByName() { return reviewedByName; }
        public void setReviewedByName(String reviewedByName) { this.reviewedByName = reviewedByName; }
        public String getReviewedAt() { return reviewedAt; }
        public void setReviewedAt(String reviewedAt) { this.reviewedAt = reviewedAt; }
        public String getReviewNote() { return reviewNote; }
        public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    }
}
