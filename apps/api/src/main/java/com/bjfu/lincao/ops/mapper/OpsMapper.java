package com.bjfu.lincao.ops.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.ops.dto.OpsDtos;

/**
 * 设备运维只读仓储：状态时间线、离线设备、维护履历。
 * 组织范围：状态表有 region_id（经 core_region 反查），维护表经 core_device.org_id 反查。
 */
public interface OpsMapper {

    @DataScope(column = "s.region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            <script>
            SELECT s.status_id      AS statusId,
                   s.device_id      AS deviceId,
                   s.region_id      AS regionId,
                   DATE_FORMAT(s.collect_at, '%Y-%m-%dT%H:%i:%sZ') AS collectAt,
                   s.run_status     AS runStatus,
                   s.battery_pct    AS batteryPct,
                   s.signal_strength AS signalStrength,
                   s.source_type    AS sourceType
              FROM ops_device_status s
             WHERE s.device_id = #{deviceId}
               <if test='from != null'> AND s.collect_at &gt;= #{from} </if>
               <if test='to != null'> AND s.collect_at &lt; #{to} </if>
             ORDER BY s.collect_at DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<OpsDtos.DeviceStatus> statuses(@Param("deviceId") long deviceId,
                                        @Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to,
                                        @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            <script>
            SELECT COUNT(*) FROM ops_device_status
             WHERE device_id = #{deviceId}
               <if test='from != null'> AND collect_at &gt;= #{from} </if>
               <if test='to != null'> AND collect_at &lt; #{to} </if>
            </script>
            """)
    long countStatuses(@Param("deviceId") long deviceId,
                       @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @DataScope(column = "region_id", via = "core_region", viaKey = "region_id")
    @Select("""
            SELECT device_id      AS deviceId,
                   device_code    AS deviceCode,
                   device_name    AS deviceName,
                   device_type    AS deviceType,
                   region_id      AS regionId,
                   DATE_FORMAT(last_reported_at, '%Y-%m-%dT%H:%i:%sZ') AS lastReportedAt,
                   offline_hours  AS offlineHours
              FROM v_ops_offline_device
             ORDER BY offline_hours DESC
            """)
    List<OpsDtos.OfflineDevice> offlineDevices();

    @DataScope(column = "d.org_id")
    @Select("""
            <script>
            SELECT m.maintenance_id   AS maintenanceId,
                   m.maintenance_code AS maintenanceCode,
                   m.device_id        AS deviceId,
                   d.device_code      AS deviceCode,
                   d.device_name      AS deviceName,
                   m.maintenance_type AS maintenanceType,
                   DATE_FORMAT(m.started_at,  '%Y-%m-%dT%H:%i:%sZ') AS startedAt,
                   DATE_FORMAT(m.finished_at, '%Y-%m-%dT%H:%i:%sZ') AS finishedAt,
                   m.maintainer_id    AS maintainerId,
                   p.person_name      AS maintainerName,
                   m.before_status    AS beforeStatus,
                   m.after_status     AS afterStatus,
                   m.content          AS content,
                   m.result           AS result,
                   m.cost             AS cost
              FROM ops_maintenance m
              JOIN core_device d ON d.device_id = m.device_id
              LEFT JOIN core_person p ON p.person_id = m.maintainer_id
             <where>
               <if test='deviceId != null'> AND m.device_id = #{deviceId} </if>
               <if test='maintenanceType != null and maintenanceType != ""'>
                 AND m.maintenance_type = #{maintenanceType}
               </if>
               <if test='from != null'> AND m.started_at &gt;= #{from} </if>
               <if test='to != null'> AND m.started_at &lt; #{to} </if>
             </where>
             ORDER BY m.started_at DESC, m.maintenance_id DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<OpsDtos.Maintenance> maintenances(@Param("deviceId") Long deviceId,
                                           @Param("maintenanceType") String maintenanceType,
                                           @Param("from") LocalDateTime from,
                                           @Param("to") LocalDateTime to,
                                           @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "d.org_id")
    @Select("""
            <script>
            SELECT COUNT(*)
              FROM ops_maintenance m
              JOIN core_device d ON d.device_id = m.device_id
             <where>
               <if test='deviceId != null'> AND m.device_id = #{deviceId} </if>
               <if test='maintenanceType != null and maintenanceType != ""'>
                 AND m.maintenance_type = #{maintenanceType}
               </if>
               <if test='from != null'> AND m.started_at &gt;= #{from} </if>
               <if test='to != null'> AND m.started_at &lt; #{to} </if>
             </where>
            </script>
            """)
    long countMaintenances(@Param("deviceId") Long deviceId,
                           @Param("maintenanceType") String maintenanceType,
                           @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO ops_maintenance
              (maintenance_id, maintenance_code, device_id, maintenance_type, planned_at,
               started_at, finished_at, maintainer_id, before_status, after_status,
               content, result, cost, idempotency_key, request_hash)
            VALUES
              (#{maintenanceId}, #{maintenanceCode}, #{deviceId}, #{maintenanceType}, #{plannedAt},
               #{startedAt}, #{finishedAt}, #{maintainerId}, #{beforeStatus}, #{afterStatus},
               #{content}, #{result}, #{cost}, #{idempotencyKey}, #{requestHash})
            """)
    int insertMaintenance(@Param("maintenanceId") long maintenanceId,
                          @Param("idempotencyKey") String idempotencyKey,
                          @Param("requestHash") String requestHash,
                          @Param("maintenanceCode") String maintenanceCode,
                          @Param("deviceId") long deviceId,
                          @Param("maintenanceType") String maintenanceType,
                          @Param("plannedAt") LocalDateTime plannedAt,
                          @Param("startedAt") LocalDateTime startedAt,
                          @Param("finishedAt") LocalDateTime finishedAt,
                          @Param("maintainerId") long maintainerId,
                          @Param("beforeStatus") String beforeStatus,
                          @Param("afterStatus") String afterStatus,
                          @Param("content") String content,
                          @Param("result") String result,
                          @Param("cost") java.math.BigDecimal cost);

    @Select("SELECT COUNT(*) FROM ops_maintenance WHERE device_id = #{deviceId} AND started_at = #{startedAt}")
    long countDeviceStart(@Param("deviceId") long deviceId, @Param("startedAt") LocalDateTime startedAt);

    @Select("""
            SELECT run_status
              FROM ops_device_status
             WHERE device_id = #{deviceId} AND collect_at <= #{at}
             ORDER BY collect_at DESC
             LIMIT 1
            """)
    String statusAt(@Param("deviceId") long deviceId, @Param("at") LocalDateTime at);

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO sys_sequence (seq_name, next_val) VALUES ('MNT', 1)
            ON DUPLICATE KEY UPDATE next_val = next_val + 1
            """)
    int bumpMntSequence();

    @Select("SELECT next_val FROM sys_sequence WHERE seq_name = 'MNT'")
    Long mntSequence();

    @Select("""
            SELECT COUNT(*)
              FROM core_device d
             WHERE d.device_id = #{deviceId}
               AND d.install_region_id IN (
                   SELECT region_id FROM core_region
                    WHERE org_id IN (SELECT org_id FROM core_org WHERE org_path LIKE CONCAT(#{orgPath}, '%')))
            """)
    long countDevice(@Param("deviceId") long deviceId, @Param("orgPath") String orgPath);

    @Select("""
            SELECT m.maintenance_id   AS maintenanceId,
                   m.maintenance_code AS maintenanceCode,
                   m.device_id        AS deviceId,
                   d.device_code      AS deviceCode,
                   d.device_name      AS deviceName,
                   m.maintenance_type AS maintenanceType,
                   DATE_FORMAT(m.started_at,  '%Y-%m-%dT%H:%i:%sZ') AS startedAt,
                   DATE_FORMAT(m.finished_at, '%Y-%m-%dT%H:%i:%sZ') AS finishedAt,
                   m.maintainer_id    AS maintainerId,
                   p.person_name      AS maintainerName,
                   m.before_status    AS beforeStatus,
                   m.after_status     AS afterStatus,
                   m.content          AS content,
                   m.result           AS result,
                   m.cost             AS cost
              FROM ops_maintenance m
              JOIN core_device d ON d.device_id = m.device_id
              LEFT JOIN core_person p ON p.person_id = m.maintainer_id
             WHERE m.maintenance_id = #{maintenanceId}
            """)
    OpsDtos.Maintenance maintenanceById(@Param("maintenanceId") long maintenanceId);

    @Select("""
            SELECT maintenance_id AS maintenanceId, request_hash AS requestHash
              FROM ops_maintenance
             WHERE idempotency_key = #{key}
            """)
    IdemRow maintenanceByScope(@Param("key") String key);

    @Select("""
            SELECT CASE WHEN d.model LIKE '%虚拟%' OR d.model IN ('ERA5-Land','DEMO-SIM') THEN 1 ELSE 0 END
              FROM core_device d
             WHERE d.device_id = #{deviceId}
            """)
    Integer deviceVirtual(@Param("deviceId") long deviceId);

    class IdemRow {
        private String maintenanceId;
        private String requestHash;

        public String getMaintenanceId() { return maintenanceId; }
        public void setMaintenanceId(String maintenanceId) { this.maintenanceId = maintenanceId; }
        public String getRequestHash() { return requestHash; }
        public void setRequestHash(String requestHash) { this.requestHash = requestHash; }
    }
}
