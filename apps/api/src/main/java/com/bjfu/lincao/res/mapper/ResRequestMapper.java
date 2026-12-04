package com.bjfu.lincao.res.mapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 资源变更申请仓储。组织范围用 org_path 前缀显式过滤（涉及 FOR UPDATE 时不能用 @DataScope）。
 */
public interface ResRequestMapper {

    @Insert("""
            INSERT INTO res_change_request
              (request_id, request_code, org_id, status, version, growth_status, reason, item_count,
               submitted_by, submitted_person, submitted_at, idempotency_key, request_hash)
            VALUES
              (#{requestId}, #{requestCode}, #{orgId}, 'PENDING_REVIEW', 1, #{growthStatus}, #{reason},
               #{itemCount}, #{submittedBy}, #{submittedPerson}, UTC_TIMESTAMP(), #{idempotencyKey},
               #{requestHash})
            """)
    int insertRequest(@Param("requestId") long requestId, @Param("requestCode") String requestCode,
                      @Param("orgId") long orgId, @Param("growthStatus") String growthStatus,
                      @Param("reason") String reason, @Param("itemCount") int itemCount,
                      @Param("submittedBy") long submittedBy, @Param("submittedPerson") Long submittedPerson,
                      @Param("idempotencyKey") String idempotencyKey, @Param("requestHash") String requestHash);

    @Insert("""
            INSERT INTO res_change_request_item
              (request_id, resource_id, resource_code, species_name, region_id, org_id,
               before_growth, after_growth)
            VALUES
              (#{requestId}, #{resourceId}, #{resourceCode}, #{speciesName}, #{regionId}, #{orgId},
               #{beforeGrowth}, #{afterGrowth})
            """)
    int insertItem(@Param("requestId") long requestId, @Param("resourceId") long resourceId,
                   @Param("resourceCode") String resourceCode, @Param("speciesName") String speciesName,
                   @Param("regionId") long regionId, @Param("orgId") long orgId,
                   @Param("beforeGrowth") String beforeGrowth, @Param("afterGrowth") String afterGrowth);

    @Select("""
            SELECT request_id AS requestId, request_hash AS requestHash
              FROM res_change_request
             WHERE idempotency_key = #{key}
            """)
    IdemRow requestByScope(@Param("key") String key);

    class IdemRow {
        private String requestId;
        private String requestHash;

        public String getRequestId() { return requestId; }
        public void setRequestId(String requestId) { this.requestId = requestId; }
        public String getRequestHash() { return requestHash; }
        public void setRequestHash(String requestHash) { this.requestHash = requestHash; }
    }

    @Select("""
            SELECT r.request_id AS requestId, r.request_code AS requestCode, r.org_id AS orgId,
                   r.status AS status, r.version AS version, r.growth_status AS growthStatus,
                   r.reason AS reason, r.item_count AS itemCount,
                   r.submitted_by AS submittedBy, r.submitted_at AS submittedAt,
                   r.reviewed_by AS reviewedBy, r.reviewed_at AS reviewedAt,
                   r.review_reason AS reviewReason, r.applied_at AS appliedAt,
                   r.applied_count AS appliedCount, r.applied_batch_id AS appliedBatchId
              FROM res_change_request r
             WHERE r.request_id = #{requestId}
            """)
    RequestRow find(@Param("requestId") long requestId);

    @Select("""
            SELECT r.request_id AS requestId, r.request_code AS requestCode, r.org_id AS orgId,
                   r.status AS status, r.version AS version, r.growth_status AS growthStatus,
                   r.reason AS reason, r.item_count AS itemCount,
                   r.submitted_by AS submittedBy, r.submitted_at AS submittedAt,
                   r.reviewed_by AS reviewedBy, r.reviewed_at AS reviewedAt,
                   r.review_reason AS reviewReason, r.applied_at AS appliedAt,
                   r.applied_count AS appliedCount, r.applied_batch_id AS appliedBatchId
              FROM res_change_request r
             WHERE r.request_id = #{requestId}
             FOR UPDATE
            """)
    RequestRow lock(@Param("requestId") long requestId);

    @Select("""
            <script>
            SELECT r.request_id AS requestId, r.request_code AS requestCode, r.org_id AS orgId,
                   r.status AS status, r.version AS version, r.growth_status AS growthStatus,
                   r.reason AS reason, r.item_count AS itemCount,
                   r.submitted_by AS submittedBy, r.submitted_at AS submittedAt,
                   r.reviewed_by AS reviewedBy, r.reviewed_at AS reviewedAt,
                   r.review_reason AS reviewReason, r.applied_at AS appliedAt,
                   r.applied_count AS appliedCount, r.applied_batch_id AS appliedBatchId
              FROM res_change_request r
             WHERE 1 = 1
               <if test='mine'> AND r.submitted_by = #{accountId} </if>
               <if test='!mine'>
                 AND r.org_id IN (SELECT org_id FROM core_org WHERE org_path LIKE CONCAT(#{orgPath}, '%'))
               </if>
               <if test='status != null and status != ""'> AND r.status = #{status} </if>
             ORDER BY r.submitted_at DESC, r.request_id DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<RequestRow> page(@Param("mine") boolean mine, @Param("accountId") long accountId,
                          @Param("orgPath") String orgPath, @Param("status") String status,
                          @Param("size") int size, @Param("offset") int offset);

    @Select("""
            <script>
            SELECT COUNT(*)
              FROM res_change_request r
             WHERE 1 = 1
               <if test='mine'> AND r.submitted_by = #{accountId} </if>
               <if test='!mine'>
                 AND r.org_id IN (SELECT org_id FROM core_org WHERE org_path LIKE CONCAT(#{orgPath}, '%'))
               </if>
               <if test='status != null and status != ""'> AND r.status = #{status} </if>
            </script>
            """)
    long count(@Param("mine") boolean mine, @Param("accountId") long accountId,
               @Param("orgPath") String orgPath, @Param("status") String status);

    @Select("""
            SELECT i.resource_id AS resourceId, i.resource_code AS resourceCode,
                   i.species_name AS speciesName, i.region_id AS regionId,
                   g.region_name AS regionName,
                   i.before_growth AS beforeGrowth, i.after_growth AS afterGrowth,
                   r.quantity AS quantity, r.area_ha AS areaHa
              FROM res_change_request_item i
              JOIN core_region g ON g.region_id = i.region_id
              LEFT JOIN res_resource r ON r.resource_id = i.resource_id
             WHERE i.request_id = #{requestId}
             ORDER BY i.resource_id
            """)
    List<ItemRow> items(@Param("requestId") long requestId);

    @Select("""
            SELECT resource_id AS resourceId, resource_code AS resourceCode, species_name AS speciesName,
                   growth_status AS growthStatus, region_id AS regionId, org_id AS orgId,
                   quantity AS quantity, area_ha AS areaHa
              FROM res_resource
             WHERE resource_id = #{resourceId}
               AND org_id IN (SELECT org_id FROM core_org WHERE org_path LIKE CONCAT(#{orgPath}, '%'))
             FOR UPDATE
            """)
    ResourceRow lockResource(@Param("resourceId") long resourceId, @Param("orgPath") String orgPath);

    @Update("UPDATE res_resource SET growth_status = #{growthStatus}, updated_at = UTC_TIMESTAMP() WHERE resource_id = #{resourceId}")
    int updateGrowth(@Param("resourceId") long resourceId, @Param("growthStatus") String growthStatus);

    @Update("""
            UPDATE res_change_request
               SET status = 'APPROVED', version = version + 1,
                   reviewed_by = #{reviewedBy}, reviewed_person = #{reviewedPerson},
                   reviewed_at = UTC_TIMESTAMP(), applied_at = UTC_TIMESTAMP(),
                   applied_batch_id = #{batchId}, applied_count = #{appliedCount}
             WHERE request_id = #{requestId} AND status = 'PENDING_REVIEW' AND version = #{version}
            """)
    int approve(@Param("requestId") long requestId, @Param("version") int version,
                @Param("reviewedBy") long reviewedBy, @Param("reviewedPerson") Long reviewedPerson,
                @Param("batchId") String batchId, @Param("appliedCount") int appliedCount);

    @Update("""
            UPDATE res_change_request
               SET status = 'REJECTED', version = version + 1,
                   reviewed_by = #{reviewedBy}, reviewed_person = #{reviewedPerson},
                   reviewed_at = UTC_TIMESTAMP(), review_reason = #{reason}
             WHERE request_id = #{requestId} AND status = 'PENDING_REVIEW' AND version = #{version}
            """)
    int reject(@Param("requestId") long requestId, @Param("version") int version,
               @Param("reviewedBy") long reviewedBy, @Param("reviewedPerson") Long reviewedPerson,
               @Param("reason") String reason);

    @Insert("""
            INSERT INTO res_resource_change
              (change_id, resource_id, org_id, resource_type, change_type, change_reason,
               quantity_before, quantity_after, area_before_ha, area_after_ha,
               growth_before, growth_after, region_before, region_after,
               changed_at, operator_id, batch_id)
            VALUES
              (#{changeId}, #{resourceId}, #{orgId}, #{resourceType}, 'UPDATE', #{reason},
               #{quantity}, #{quantity}, #{areaHa}, #{areaHa},
               #{growthBefore}, #{growthAfter}, #{regionId}, #{regionId},
               UTC_TIMESTAMP(), #{operatorId}, #{batchId})
            """)
    int insertChange(@Param("changeId") long changeId, @Param("resourceId") long resourceId,
                     @Param("orgId") long orgId, @Param("resourceType") String resourceType,
                     @Param("reason") String reason, @Param("quantity") Integer quantity,
                     @Param("areaHa") BigDecimal areaHa,
                     @Param("growthBefore") String growthBefore, @Param("growthAfter") String growthAfter,
                     @Param("regionId") long regionId, @Param("operatorId") long operatorId,
                     @Param("batchId") String batchId);

    @Insert("""
            INSERT INTO sys_sequence (seq_name, next_val) VALUES ('REQ', 1)
            ON DUPLICATE KEY UPDATE next_val = next_val + 1
            """)
    int bumpReqSequence();

    @Select("SELECT next_val FROM sys_sequence WHERE seq_name = 'REQ'")
    Long reqSequence();

    @Select("SELECT person_id FROM platform_account WHERE account_id = #{accountId}")
    Long personOfAccount(@Param("accountId") long accountId);

    @Select("SELECT account_name FROM platform_account WHERE account_id = #{accountId}")
    String accountName(@Param("accountId") long accountId);

    @Select("SELECT org_id FROM platform_account WHERE account_id = #{accountId}")
    Long orgOfAccount(@Param("accountId") long accountId);

    
    @Select("SELECT COUNT(*) FROM core_org WHERE org_id = #{orgId} AND org_path LIKE CONCAT(#{orgPath}, '%')")
    long orgInScope(@Param("orgId") long orgId, @Param("orgPath") String orgPath);

    @Select("SELECT change_id FROM res_resource_change WHERE batch_id = #{batchId} ORDER BY change_id")
    java.util.List<String> changeIdsOfBatch(@Param("batchId") String batchId);

class RequestRow {
        private Long requestId;
        private String requestCode;
        private Long orgId;
        private String status;
        private Integer version;
        private String growthStatus;
        private String reason;
        private Integer itemCount;
        private Long submittedBy;
        private LocalDateTime submittedAt;
        private Long reviewedBy;
        private LocalDateTime reviewedAt;
        private String reviewReason;
        private LocalDateTime appliedAt;
        private Integer appliedCount;
        private String appliedBatchId;

        public Long getRequestId() { return requestId; }
        public void setRequestId(Long requestId) { this.requestId = requestId; }
        public String getRequestCode() { return requestCode; }
        public void setRequestCode(String requestCode) { this.requestCode = requestCode; }
        public Long getOrgId() { return orgId; }
        public void setOrgId(Long orgId) { this.orgId = orgId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Integer getVersion() { return version; }
        public void setVersion(Integer version) { this.version = version; }
        public String getGrowthStatus() { return growthStatus; }
        public void setGrowthStatus(String growthStatus) { this.growthStatus = growthStatus; }
        public String getReason() { return reason; }
        public void setReason(String reason) { this.reason = reason; }
        public Integer getItemCount() { return itemCount; }
        public void setItemCount(Integer itemCount) { this.itemCount = itemCount; }
        public Long getSubmittedBy() { return submittedBy; }
        public void setSubmittedBy(Long submittedBy) { this.submittedBy = submittedBy; }
        public LocalDateTime getSubmittedAt() { return submittedAt; }
        public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
        public Long getReviewedBy() { return reviewedBy; }
        public void setReviewedBy(Long reviewedBy) { this.reviewedBy = reviewedBy; }
        public LocalDateTime getReviewedAt() { return reviewedAt; }
        public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
        public String getReviewReason() { return reviewReason; }
        public void setReviewReason(String reviewReason) { this.reviewReason = reviewReason; }
        public LocalDateTime getAppliedAt() { return appliedAt; }
        public void setAppliedAt(LocalDateTime appliedAt) { this.appliedAt = appliedAt; }
        public Integer getAppliedCount() { return appliedCount; }
        public void setAppliedCount(Integer appliedCount) { this.appliedCount = appliedCount; }
        public String getAppliedBatchId() { return appliedBatchId; }
        public void setAppliedBatchId(String appliedBatchId) { this.appliedBatchId = appliedBatchId; }
    }

    class ItemRow {
        private String resourceId;
        private String resourceCode;
        private String speciesName;
        private String regionId;
        private String regionName;
        private String beforeGrowth;
        private String afterGrowth;
        private Integer quantity;
        private BigDecimal areaHa;

        public String getResourceId() { return resourceId; }
        public void setResourceId(String resourceId) { this.resourceId = resourceId; }
        public String getResourceCode() { return resourceCode; }
        public void setResourceCode(String resourceCode) { this.resourceCode = resourceCode; }
        public String getSpeciesName() { return speciesName; }
        public void setSpeciesName(String speciesName) { this.speciesName = speciesName; }
        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getRegionName() { return regionName; }
        public void setRegionName(String regionName) { this.regionName = regionName; }
        public String getBeforeGrowth() { return beforeGrowth; }
        public void setBeforeGrowth(String beforeGrowth) { this.beforeGrowth = beforeGrowth; }
        public String getAfterGrowth() { return afterGrowth; }
        public void setAfterGrowth(String afterGrowth) { this.afterGrowth = afterGrowth; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
        public BigDecimal getAreaHa() { return areaHa; }
        public void setAreaHa(BigDecimal areaHa) { this.areaHa = areaHa; }
    }

    class ResourceRow {
        private String resourceId;
        private String resourceCode;
        private String speciesName;
        private String growthStatus;
        private String regionId;
        private String orgId;
        private Integer quantity;
        private BigDecimal areaHa;

        public String getResourceId() { return resourceId; }
        public void setResourceId(String resourceId) { this.resourceId = resourceId; }
        public String getResourceCode() { return resourceCode; }
        public void setResourceCode(String resourceCode) { this.resourceCode = resourceCode; }
        public String getSpeciesName() { return speciesName; }
        public void setSpeciesName(String speciesName) { this.speciesName = speciesName; }
        public String getGrowthStatus() { return growthStatus; }
        public void setGrowthStatus(String growthStatus) { this.growthStatus = growthStatus; }
        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
        public BigDecimal getAreaHa() { return areaHa; }
        public void setAreaHa(BigDecimal areaHa) { this.areaHa = areaHa; }
    }
}
