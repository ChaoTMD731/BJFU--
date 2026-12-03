package com.bjfu.lincao.warn.dto;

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

    public record RecordItem(String warnId, String warnCode, String ruleId, String regionId,
                             String regionName, String orgId, String triggeredAt,
                             String hazardType, String warnLevel, String handleStatus,
                             String handlerId, String handlerName, String handledAt,
                             String handleResult, String content) {
    }

    /**
     * 详情 = WarnRecord 全字段（扁平展开）+ 触发快照 + 通知统计。
     * 用 @JsonUnwrapped 展开，避免出现 {"record":{...}} 这种与契约不符的嵌套。
     */
    public static final class RecordDetail {
        @com.fasterxml.jackson.annotation.JsonUnwrapped
        private final RecordItem record;
        private final JsonNode triggerSnapshot;
        private final Integer notifyTotal;
        private final Integer notifyAcked;
        private final Double ackRatePct;

        public RecordDetail(RecordItem record, JsonNode triggerSnapshot,
                            Integer notifyTotal, Integer notifyAcked, Double ackRatePct) {
            this.record = record;
            this.triggerSnapshot = triggerSnapshot;
            this.notifyTotal = notifyTotal;
            this.notifyAcked = notifyAcked;
            this.ackRatePct = ackRatePct;
        }

        public RecordItem getRecord() { return record; }
        public JsonNode getTriggerSnapshot() { return triggerSnapshot; }
        public Integer getNotifyTotal() { return notifyTotal; }
        public Integer getNotifyAcked() { return notifyAcked; }
        public Double getAckRatePct() { return ackRatePct; }
    }

    public record Notification(String notifyId, String warnId, String personId, String personName,
                               String channel, String recvStatus, String sentAt, String ackAt,
                               Integer retryCount) {
    }

    public record NotificationList(List<Notification> items, Integer totalNotify, Integer ackedCount) {
    }
}
