package com.bjfu.lincao.warn.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;

/**
 * 灾害预警只读仓储（列表/详情/通知）。组织范围用 warn_* 表自带的 org_id 过滤。
 * 条件摘要由 SQL 生成：机器判定只认 warn_rule_condition，文本仅供展示。
 * 注意：GROUP_CONCAT 内部不要写 ORDER BY —— @DataScope 依靠 " ORDER BY " 找插入点，
 * 函数内的 ORDER BY 会让它把条件插到聚合函数中间（已踩过）。
 */
public interface WarnMapper {

    @DataScope(column = "r.org_id")
    @Select("""
            <script>
            SELECT r.rule_id        AS ruleId,
                   r.rule_code      AS ruleCode,
                   r.rule_name      AS ruleName,
                   r.org_id         AS orgId,
                   r.hazard_type    AS hazardType,
                   r.warn_level     AS warnLevel,
                   r.is_active      AS isActive,
                   r.description    AS description,
                   COUNT(c.condition_id) AS conditionCount,
                   GROUP_CONCAT(CONCAT(c.metric_type,
                        CASE c.comparator WHEN 'GE' THEN '&gt;=' WHEN 'LE' THEN '&lt;='
                                          WHEN 'GT' THEN '&gt;'  WHEN 'LT' THEN '&lt;'
                                          WHEN 'EQ' THEN '='  ELSE c.comparator END,
                        c.threshold_value, IFNULL(c.unit, ''))
                        SEPARATOR ' AND ') AS conditionText
              FROM warn_rule r
              LEFT JOIN warn_rule_condition c ON c.rule_id = r.rule_id
             <where>
               <if test='hazardType != null and hazardType != ""'> AND r.hazard_type = #{hazardType} </if>
               <if test='activeOnly'> AND r.is_active = 1 </if>
             </where>
             GROUP BY r.rule_id
             ORDER BY r.rule_id
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<RuleRow> rules(@Param("hazardType") String hazardType, @Param("activeOnly") boolean activeOnly,
                        @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("""
            <script>
            SELECT COUNT(*) FROM warn_rule
             <where>
               <if test='hazardType != null and hazardType != ""'> AND hazard_type = #{hazardType} </if>
               <if test='activeOnly'> AND is_active = 1 </if>
             </where>
            </script>
            """)
    long countRules(@Param("hazardType") String hazardType, @Param("activeOnly") boolean activeOnly);

    @DataScope(column = "w.org_id")
    @Select("""
            <script>
            SELECT w.warn_id      AS warnId,
                   w.warn_code    AS warnCode,
                   w.rule_id      AS ruleId,
                   w.region_id    AS regionId,
                   g.region_name  AS regionName,
                   w.org_id       AS orgId,
                   DATE_FORMAT(w.triggered_at, '%Y-%m-%dT%H:%i:%sZ') AS triggeredAt,
                   w.hazard_type  AS hazardType,
                   w.warn_level   AS warnLevel,
                   w.handle_status AS handleStatus,
                   w.handler_id   AS handlerId,
                   p.person_name  AS handlerName,
                   DATE_FORMAT(w.handled_at, '%Y-%m-%dT%H:%i:%sZ') AS handledAt,
                   w.handle_result AS handleResult,
                   w.content      AS content
              FROM warn_record w
              JOIN core_region g ON g.region_id = w.region_id
              LEFT JOIN core_person p ON p.person_id = w.handler_id
             <where>
               <if test='regionId != null'> AND w.region_id = #{regionId} </if>
               <if test='handleStatus != null and handleStatus != ""'> AND w.handle_status = #{handleStatus} </if>
               <if test='warnLevel != null and warnLevel != ""'> AND w.warn_level = #{warnLevel} </if>
               <if test='from != null'> AND w.triggered_at &gt;= #{from} </if>
               <if test='to != null'> AND w.triggered_at &lt; #{to} </if>
             </where>
             ORDER BY w.triggered_at DESC, w.warn_id DESC
             LIMIT #{size} OFFSET #{offset}
            </script>
            """)
    List<RecordRow> records(@Param("regionId") Long regionId, @Param("handleStatus") String handleStatus,
                            @Param("warnLevel") String warnLevel,
                            @Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                            @Param("size") int size, @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("""
            <script>
            SELECT COUNT(*) FROM warn_record
             <where>
               <if test='regionId != null'> AND region_id = #{regionId} </if>
               <if test='handleStatus != null and handleStatus != ""'> AND handle_status = #{handleStatus} </if>
               <if test='warnLevel != null and warnLevel != ""'> AND warn_level = #{warnLevel} </if>
               <if test='from != null'> AND triggered_at &gt;= #{from} </if>
               <if test='to != null'> AND triggered_at &lt; #{to} </if>
             </where>
            </script>
            """)
    long countRecords(@Param("regionId") Long regionId, @Param("handleStatus") String handleStatus,
                      @Param("warnLevel") String warnLevel,
                      @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @DataScope(column = "w.org_id")
    @Select("""
            SELECT w.warn_id      AS warnId,
                   w.warn_code    AS warnCode,
                   w.rule_id      AS ruleId,
                   w.region_id    AS regionId,
                   g.region_name  AS regionName,
                   w.org_id       AS orgId,
                   DATE_FORMAT(w.triggered_at, '%Y-%m-%dT%H:%i:%sZ') AS triggeredAt,
                   w.hazard_type  AS hazardType,
                   w.warn_level   AS warnLevel,
                   w.handle_status AS handleStatus,
                   w.handler_id   AS handlerId,
                   p.person_name  AS handlerName,
                   DATE_FORMAT(w.handled_at, '%Y-%m-%dT%H:%i:%sZ') AS handledAt,
                   w.handle_result AS handleResult,
                   w.content      AS content,
                   w.trigger_snapshot AS triggerSnapshot,
                   (SELECT COUNT(*) FROM warn_notification n WHERE n.warn_id = w.warn_id) AS notifyTotal,
                   (SELECT COUNT(*) FROM warn_notification n WHERE n.warn_id = w.warn_id
                     AND n.recv_status = 'ACKED') AS notifyAcked
              FROM warn_record w
              JOIN core_region g ON g.region_id = w.region_id
              LEFT JOIN core_person p ON p.person_id = w.handler_id
             WHERE w.warn_id = #{warnId}
            """)
    DetailRow detail(@Param("warnId") long warnId);

    @DataScope(column = "w.org_id")
    @Select("""
            SELECT n.notify_id    AS notifyId,
                   n.warn_id      AS warnId,
                   n.person_id    AS personId,
                   p.person_name  AS personName,
                   n.channel      AS channel,
                   n.recv_status  AS recvStatus,
                   DATE_FORMAT(n.sent_at, '%Y-%m-%dT%H:%i:%sZ') AS sentAt,
                   DATE_FORMAT(n.ack_at,  '%Y-%m-%dT%H:%i:%sZ') AS ackAt,
                   n.retry_count  AS retryCount
              FROM warn_notification n
              JOIN warn_record w ON w.warn_id = n.warn_id
              JOIN core_person p ON p.person_id = n.person_id
             WHERE n.warn_id = #{warnId}
             ORDER BY n.notify_id
            """)
    List<NotificationRow> notifications(@Param("warnId") long warnId);


    @Select("""
            SELECT c.seq_no          AS seqNo,
                   c.metric_type     AS metricType,
                   c.comparator      AS comparator,
                   c.threshold_value AS thresholdValue,
                   c.unit            AS unit,
                   c.logic_op        AS logicOp
              FROM warn_rule_condition c
             WHERE c.rule_id = #{ruleId}
             ORDER BY c.seq_no
            """)
    List<com.bjfu.lincao.warn.dto.WarnDtos.RuleCondition> conditions(@Param("ruleId") long ruleId);

    @Select("""
            SELECT rule_id     AS ruleId,
                   rule_code   AS ruleCode,
                   rule_name   AS ruleName,
                   hazard_type AS hazardType,
                   warn_level  AS warnLevel
              FROM warn_rule
             WHERE rule_id = #{ruleId}
            """)
    RuleMeta ruleMeta(@Param("ruleId") long ruleId);

    class RuleMeta {
        private String ruleId;
        private String ruleCode;
        private String ruleName;
        private String hazardType;
        private String warnLevel;

        public String getRuleId() { return ruleId; }
        public void setRuleId(String ruleId) { this.ruleId = ruleId; }
        public String getRuleCode() { return ruleCode; }
        public void setRuleCode(String ruleCode) { this.ruleCode = ruleCode; }
        public String getRuleName() { return ruleName; }
        public void setRuleName(String ruleName) { this.ruleName = ruleName; }
        public String getHazardType() { return hazardType; }
        public void setHazardType(String hazardType) { this.hazardType = hazardType; }
        public String getWarnLevel() { return warnLevel; }
        public void setWarnLevel(String warnLevel) { this.warnLevel = warnLevel; }
    }

    
    @org.apache.ibatis.annotations.Update("""
            UPDATE warn_record
               SET handle_status = #{handleStatus},
                   handler_id    = #{handlerId},
                   handle_result = #{handleResult},
                   handled_at    = UTC_TIMESTAMP()
             WHERE warn_id = #{warnId}
            """)
    int updateHandle(@Param("warnId") long warnId,
                     @Param("handleStatus") String handleStatus,
                     @Param("handlerId") long handlerId,
                     @Param("handleResult") String handleResult,
                     @Param("fromStatus") String fromStatus);

    @Select("""
            SELECT COUNT(*)
              FROM core_region_owner o
             WHERE o.region_id = #{regionId}
               AND o.person_id = #{personId}
               AND o.start_at <= #{triggeredAt}
               AND (o.end_at IS NULL OR o.end_at > #{triggeredAt})
            """)
    long isOwnerAt(@Param("regionId") long regionId, @Param("personId") long personId,
                   @Param("triggeredAt") LocalDateTime triggeredAt);

    @Select("""
            SELECT action_id AS actionId, request_hash AS requestHash
              FROM warn_action_log
             WHERE idempotency_key = #{key}
            """)
    ActionRow actionByScope(@Param("key") String key);

    class ActionRow {
        private String actionId;
        private String requestHash;

        public String getActionId() { return actionId; }
        public void setActionId(String actionId) { this.actionId = actionId; }
        public String getRequestHash() { return requestHash; }
        public void setRequestHash(String requestHash) { this.requestHash = requestHash; }
    }

    @org.apache.ibatis.annotations.Insert("""
            INSERT INTO warn_action_log
              (action_id, warn_id, action, from_status, to_status, person_id, account_id,
               result_text, idempotency_key, request_hash, trace_id)
            VALUES
              (#{actionId}, #{warnId}, #{action}, #{fromStatus}, #{toStatus}, #{personId},
               #{accountId}, #{resultText}, #{idempotencyKey}, #{requestHash}, #{traceId})
            """)
    int insertAction(@Param("actionId") long actionId, @Param("warnId") long warnId,
                     @Param("action") String action, @Param("fromStatus") String fromStatus,
                     @Param("toStatus") String toStatus, @Param("personId") long personId,
                     @Param("accountId") long accountId, @Param("resultText") String resultText,
                     @Param("idempotencyKey") String idempotencyKey,
                     @Param("requestHash") String requestHash, @Param("traceId") String traceId);

class RuleRow {
        private String ruleId;
        private String ruleCode;
        private String ruleName;
        private String orgId;
        private String hazardType;
        private String warnLevel;
        private Boolean isActive;
        private String description;
        private Integer conditionCount;
        private String conditionText;

        public String getRuleId() { return ruleId; }
        public void setRuleId(String ruleId) { this.ruleId = ruleId; }
        public String getRuleCode() { return ruleCode; }
        public void setRuleCode(String ruleCode) { this.ruleCode = ruleCode; }
        public String getRuleName() { return ruleName; }
        public void setRuleName(String ruleName) { this.ruleName = ruleName; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public String getHazardType() { return hazardType; }
        public void setHazardType(String hazardType) { this.hazardType = hazardType; }
        public String getWarnLevel() { return warnLevel; }
        public void setWarnLevel(String warnLevel) { this.warnLevel = warnLevel; }
        public Boolean getIsActive() { return isActive; }
        public void setIsActive(Boolean isActive) { this.isActive = isActive; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public Integer getConditionCount() { return conditionCount; }
        public void setConditionCount(Integer conditionCount) { this.conditionCount = conditionCount; }
        public String getConditionText() { return conditionText; }
        public void setConditionText(String conditionText) { this.conditionText = conditionText; }
    }

    class RecordRow {
        private String warnId;
        private String warnCode;
        private String ruleId;
        private String regionId;
        private String regionName;
        private String orgId;
        private String triggeredAt;
        private String hazardType;
        private String warnLevel;
        private String handleStatus;
        private String handlerId;
        private String handlerName;
        private String handledAt;
        private String handleResult;
        private String content;

        public String getWarnId() { return warnId; }
        public void setWarnId(String warnId) { this.warnId = warnId; }
        public String getWarnCode() { return warnCode; }
        public void setWarnCode(String warnCode) { this.warnCode = warnCode; }
        public String getRuleId() { return ruleId; }
        public void setRuleId(String ruleId) { this.ruleId = ruleId; }
        public String getRegionId() { return regionId; }
        public void setRegionId(String regionId) { this.regionId = regionId; }
        public String getRegionName() { return regionName; }
        public void setRegionName(String regionName) { this.regionName = regionName; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public String getTriggeredAt() { return triggeredAt; }
        public void setTriggeredAt(String triggeredAt) { this.triggeredAt = triggeredAt; }
        public String getHazardType() { return hazardType; }
        public void setHazardType(String hazardType) { this.hazardType = hazardType; }
        public String getWarnLevel() { return warnLevel; }
        public void setWarnLevel(String warnLevel) { this.warnLevel = warnLevel; }
        public String getHandleStatus() { return handleStatus; }
        public void setHandleStatus(String handleStatus) { this.handleStatus = handleStatus; }
        public String getHandlerId() { return handlerId; }
        public void setHandlerId(String handlerId) { this.handlerId = handlerId; }
        public String getHandlerName() { return handlerName; }
        public void setHandlerName(String handlerName) { this.handlerName = handlerName; }
        public String getHandledAt() { return handledAt; }
        public void setHandledAt(String handledAt) { this.handledAt = handledAt; }
        public String getHandleResult() { return handleResult; }
        public void setHandleResult(String handleResult) { this.handleResult = handleResult; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
    }

    class DetailRow extends RecordRow {
        private String triggerSnapshot;
        private Integer notifyTotal;
        private Integer notifyAcked;

        public String getTriggerSnapshot() { return triggerSnapshot; }
        public void setTriggerSnapshot(String triggerSnapshot) { this.triggerSnapshot = triggerSnapshot; }
        public Integer getNotifyTotal() { return notifyTotal; }
        public void setNotifyTotal(Integer notifyTotal) { this.notifyTotal = notifyTotal; }
        public Integer getNotifyAcked() { return notifyAcked; }
        public void setNotifyAcked(Integer notifyAcked) { this.notifyAcked = notifyAcked; }
    }

    class NotificationRow {
        private String notifyId;
        private String warnId;
        private String personId;
        private String personName;
        private String channel;
        private String recvStatus;
        private String sentAt;
        private String ackAt;
        private Integer retryCount;

        public String getNotifyId() { return notifyId; }
        public void setNotifyId(String notifyId) { this.notifyId = notifyId; }
        public String getWarnId() { return warnId; }
        public void setWarnId(String warnId) { this.warnId = warnId; }
        public String getPersonId() { return personId; }
        public void setPersonId(String personId) { this.personId = personId; }
        public String getPersonName() { return personName; }
        public void setPersonName(String personName) { this.personName = personName; }
        public String getChannel() { return channel; }
        public void setChannel(String channel) { this.channel = channel; }
        public String getRecvStatus() { return recvStatus; }
        public void setRecvStatus(String recvStatus) { this.recvStatus = recvStatus; }
        public String getSentAt() { return sentAt; }
        public void setSentAt(String sentAt) { this.sentAt = sentAt; }
        public String getAckAt() { return ackAt; }
        public void setAckAt(String ackAt) { this.ackAt = ackAt; }
        public Integer getRetryCount() { return retryCount; }
        public void setRetryCount(Integer retryCount) { this.retryCount = retryCount; }
    }
}
