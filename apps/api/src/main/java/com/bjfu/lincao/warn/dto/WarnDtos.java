package com.bjfu.lincao.warn.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 灾害预警只读 DTO（契约：docs/api/paths/warn.yaml）。
 * ID 一律字符串；时间 UTC 带 Z。
 */
public final class WarnDtos {

    private WarnDtos() {
    }

    public record RuleItem(String ruleId, String ruleCode, String ruleName, String orgId,
                           String hazardType, String warnLevel, Boolean isActive,
                           String description, Integer conditionCount, String conditionText) {
    }

    /** 单条结构化条件：机器判定用，供"历史预警为什么触发"回溯。 */
    public record RuleCondition(Integer seqNo, String metricType, String comparator,
                                BigDecimal thresholdValue, String unit, String logicOp) {
    }

    /** 触发时使用的规则快照（阈值 + 单位）。 */
    public record RuleSnapshot(String ruleId, String ruleCode, String ruleName,
                               String hazardType, String warnLevel,
                               List<RuleCondition> conditions) {
    }

    public record RecordItem(String warnId, String warnCode, String ruleId, String regionId,
                             String regionName, String orgId, String triggeredAt,
                             String hazardType, String warnLevel, String handleStatus,
                             String handlerId, String handlerName, String handledAt,
                             String handleResult, String content) {
    }

    /**
     * 详情 = WarnRecord 全字段（扁平展开）+ 触发快照 + 规则阈值 + 通知统计 + 可执行动作。
     * actions 由服务端判定；写接口未开放前恒为空数组（见契约说明）。
     */
    public static final class RecordDetail {
        @com.fasterxml.jackson.annotation.JsonUnwrapped
        private final RecordItem record;
        private final JsonNode triggerSnapshot;
        private final RuleSnapshot rule;
        private final Integer notifyTotal;
        private final Integer notifyAcked;
        private final Double ackRatePct;
        private final List<String> actions;

        public RecordDetail(RecordItem record, JsonNode triggerSnapshot, RuleSnapshot rule,
                            Integer notifyTotal, Integer notifyAcked, Double ackRatePct,
                            List<String> actions) {
            this.record = record;
            this.triggerSnapshot = triggerSnapshot;
            this.rule = rule;
            this.notifyTotal = notifyTotal;
            this.notifyAcked = notifyAcked;
            this.ackRatePct = ackRatePct;
            this.actions = actions;
        }

        public RecordItem getRecord() { return record; }
        public JsonNode getTriggerSnapshot() { return triggerSnapshot; }
        public RuleSnapshot getRule() { return rule; }
        public Integer getNotifyTotal() { return notifyTotal; }
        public Integer getNotifyAcked() { return notifyAcked; }
        public Double getAckRatePct() { return ackRatePct; }
        public List<String> getActions() { return actions; }
    }

    /** 接警/结案请求：handlerId 必须是触发时刻该区域负责人之一（数据库触发器会再校验）。 */
    public record HandleRequest(String handleStatus, String handlerId, String handleResult) {
    }

    public record Notification(String notifyId, String warnId, String personId, String personName,
                               String channel, String recvStatus, String sentAt, String ackAt,
                               Integer retryCount) {
    }

    public record NotificationList(List<Notification> items, Integer totalNotify, Integer ackedCount) {
    }
}
