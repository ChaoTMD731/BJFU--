package com.bjfu.lincao.res.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.res.dto.ResDtos;

/**
 * 资源管理只读仓储（台账 / 变更流水 / 两个统计视图）。
 * 组织范围用 res_* 表自带的 org_id 过滤；统计按区域时用 core_region.org_id。
 */
public interface ResMapper {

    @DataScope(column = "r.org_id")
    @Select("""
            <script>
            SELECT r.resource_id   AS resourceId,
                   r.resource_code AS resourceCode,
                   r.resource_type AS resourceType,
                   r.region_id     AS regionId,
                   r.org_id        AS orgId,
                   r.species_name  AS speciesName,
                   r.quantity      AS quantity,
                   r.area_ha       AS areaHa,
                   r.growth_status AS growthStatus,
                   DATE_FORMAT(r.planted_at, '%Y-%m-%d') AS plantedAt,
                   DATE_FORMAT(r.created_at, '%Y-%m-%dT%H:%i:%sZ') AS createdAt,
                   DATE_FORMAT(r.updated_at, '%Y-%m-%dT%H:%i:%sZ') AS updatedAt
              FROM res_resource r
             <where>
               <if test='regionId != null'> AND r.region_id = #{regionId} </if>
               <if test='resourceType != null and resourceType != ""'> AND r.resource_type = #{resourceType} </if>
               <if test='growthStatus != null and growthStatus != ""'> AND r.growth_status = #{growthStatus} </if>
               <if test='keyword != null and keyword != ""'>
                 AND (r.resource_code LIKE CONCAT('%', #{keyword}, '%')
                      OR r.species_name LIKE CONCAT('%', #{keyword}, '%'))
               </if>
             </where>
             ORDER BY r.resource_code
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<ResDtos.Resource> resources(@Param("regionId") Long regionId,
                                     @Param("resourceType") String resourceType,
                                     @Param("growthStatus") String growthStatus,
                                     @Param("keyword") String keyword,
                                     @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("""
            <script>
            SELECT COUNT(*) FROM res_resource
             <where>
               <if test='regionId != null'> AND region_id = #{regionId} </if>
               <if test='resourceType != null and resourceType != ""'> AND resource_type = #{resourceType} </if>
               <if test='growthStatus != null and growthStatus != ""'> AND growth_status = #{growthStatus} </if>
               <if test='keyword != null and keyword != ""'>
                 AND (resource_code LIKE CONCAT('%', #{keyword}, '%')
                      OR species_name LIKE CONCAT('%', #{keyword}, '%'))
               </if>
             </where>
            </script>
            """)
    long countResources(@Param("regionId") Long regionId,
                        @Param("resourceType") String resourceType,
                        @Param("growthStatus") String growthStatus,
                        @Param("keyword") String keyword);

    @DataScope(column = "g.org_id")
    @Select("""
            <script>
            SELECT g.region_id   AS regionId,
                   g.region_code AS regionCode,
                   g.region_name AS regionName,
                   g.region_type AS regionType,
                   g.org_id      AS orgId,
                   g.is_active   AS isActive,
                   COALESCE(SUM(CASE WHEN r.resource_type = 'TREE'  THEN r.quantity END), 0) AS treeQuantity,
                   COALESCE(SUM(CASE WHEN r.resource_type = 'GRASS' THEN r.area_ha  END), 0) AS grassAreaHa,
                   COUNT(r.resource_id) AS resourceCount,
                   DATE_FORMAT(MAX(r.updated_at), '%Y-%m-%dT%H:%i:%sZ') AS lastUpdatedAt
              FROM core_region g
              LEFT JOIN res_resource r ON r.region_id = g.region_id
             <where>
               <if test='regionId != null'> AND g.region_id = #{regionId} </if>
               <if test='regionType != null and regionType != ""'> AND g.region_type = #{regionType} </if>
             </where>
             GROUP BY g.region_id, g.region_code, g.region_name, g.region_type, g.org_id, g.is_active
             ORDER BY g.region_id
            </script>
            """)
    List<ResDtos.RegionStock> regionStock(@Param("regionId") Long regionId,
                                          @Param("regionType") String regionType);

    @DataScope(column = "org_id")
    @Select("""
            <script>
            SELECT org_id        AS orgId,
                   resource_type AS resourceType,
                   growth_status AS growthStatus,
                   COUNT(*)      AS resourceCount,
                   SUM(CASE WHEN resource_type = 'TREE'  THEN quantity END) AS totalQuantity,
                   SUM(CASE WHEN resource_type = 'GRASS' THEN area_ha  END) AS totalAreaHa,
                   DATE_FORMAT(MAX(updated_at), '%Y-%m-%dT%H:%i:%sZ') AS lastUpdatedAt
              FROM res_resource
             <where>
               <if test='orgId != null'> AND org_id = #{orgId} </if>
               <if test='resourceType != null and resourceType != ""'> AND resource_type = #{resourceType} </if>
               <if test='growthStatus != null and growthStatus != ""'> AND growth_status = #{growthStatus} </if>
             </where>
             GROUP BY org_id, resource_type, growth_status
             ORDER BY org_id, resource_type, growth_status
            </script>
            """)
    List<ResDtos.TypeSummary> typeSummary(@Param("orgId") Long orgId,
                                          @Param("resourceType") String resourceType,
                                          @Param("growthStatus") String growthStatus);

    @DataScope(column = "c.org_id")
    @Select("""
            <script>
            SELECT c.change_id      AS changeId,
                   c.resource_id    AS resourceId,
                   r.resource_code  AS resourceCode,
                   r.species_name   AS speciesName,
                   c.resource_type  AS resourceType,
                   c.change_type    AS changeType,
                   CASE WHEN c.change_type = 'UPDATE' AND c.region_before &lt;&gt; c.region_after THEN 'MIGRATE'
                        WHEN c.change_type = 'UPDATE' THEN 'STATUS_UPDATE'
                        ELSE c.change_type END AS changeKind,
                   c.change_reason  AS changeReason,
                   c.quantity_before AS quantityBefore,
                   c.quantity_after  AS quantityAfter,
                   c.area_before_ha  AS areaBeforeHa,
                   c.area_after_ha   AS areaAfterHa,
                   c.growth_before   AS growthBefore,
                   c.growth_after    AS growthAfter,
                   c.region_before   AS regionBefore,
                   rb.region_name    AS regionBeforeName,
                   c.region_after    AS regionAfter,
                   ra.region_name    AS regionAfterName,
                   c.operator_id     AS operatorId,
                   p.person_name     AS operatorName,
                   DATE_FORMAT(c.changed_at, '%Y-%m-%dT%H:%i:%sZ') AS changedAt,
                   c.batch_id        AS batchId,
                   c.org_id          AS orgId
              FROM res_resource_change c
              JOIN res_resource r ON r.resource_id = c.resource_id
              JOIN core_region rb ON rb.region_id = c.region_before
              JOIN core_region ra ON ra.region_id = c.region_after
              LEFT JOIN core_person p ON p.person_id = c.operator_id
             <where>
               <if test='resourceId != null'> AND c.resource_id = #{resourceId} </if>
               <if test='regionId != null'> AND c.region_after = #{regionId} </if>
               <if test='resourceType != null and resourceType != ""'> AND c.resource_type = #{resourceType} </if>
               <if test='changeType != null and changeType != ""'> AND c.change_type = #{changeType} </if>
               <if test='changeKind != null and changeKind != ""'>
                 <choose>
                   <when test='changeKind == "MIGRATE"'>
                     AND c.change_type = 'UPDATE' AND c.region_before &lt;&gt; c.region_after
                   </when>
                   <when test='changeKind == "STATUS_UPDATE"'>
                     AND c.change_type = 'UPDATE' AND c.region_before = c.region_after
                   </when>
                   <otherwise>
                     AND c.change_type = #{changeKind}
                   </otherwise>
                 </choose>
               </if>
               <if test='from != null'> AND c.changed_at &gt;= #{from} </if>
               <if test='to != null'> AND c.changed_at &lt; #{to} </if>
             </where>
             ORDER BY c.changed_at DESC, c.change_id DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<ResDtos.Change> changes(@Param("resourceId") Long resourceId, @Param("regionId") Long regionId,
                                 @Param("resourceType") String resourceType,
                                 @Param("changeType") String changeType,
                                 @Param("changeKind") String changeKind,
                                 @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                 @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("""
            <script>
            SELECT COUNT(*) FROM res_resource_change
             <where>
               <if test='resourceId != null'> AND resource_id = #{resourceId} </if>
               <if test='regionId != null'> AND region_after = #{regionId} </if>
               <if test='resourceType != null and resourceType != ""'> AND resource_type = #{resourceType} </if>
               <if test='changeType != null and changeType != ""'> AND change_type = #{changeType} </if>
               <if test='changeKind != null and changeKind != ""'>
                 <choose>
                   <when test='changeKind == "MIGRATE"'>
                     AND change_type = 'UPDATE' AND region_before &lt;&gt; region_after
                   </when>
                   <when test='changeKind == "STATUS_UPDATE"'>
                     AND change_type = 'UPDATE' AND region_before = region_after
                   </when>
                   <otherwise>
                     AND change_type = #{changeKind}
                   </otherwise>
                 </choose>
               </if>
               <if test='from != null'> AND changed_at &gt;= #{from} </if>
               <if test='to != null'> AND changed_at &lt; #{to} </if>
             </where>
            </script>
            """)
    long countChanges(@Param("resourceId") Long resourceId, @Param("regionId") Long regionId,
                      @Param("resourceType") String resourceType,
                      @Param("changeType") String changeType,
                      @Param("changeKind") String changeKind,
                      @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
