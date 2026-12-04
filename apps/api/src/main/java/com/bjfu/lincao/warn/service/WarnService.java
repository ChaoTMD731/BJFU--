package com.bjfu.lincao.warn.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.warn.dto.WarnDtos;
import com.bjfu.lincao.warn.mapper.WarnMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 灾害预警只读服务（P1 第一条链路）：规则、记录列表、记录详情、通知回执。
 * 处理动作（PATCH）属于写路径，本轮不开放。
 */
@Service
public class WarnService {

    private static final int MAX_SIZE = 100;

    private final WarnMapper mapper;
    private final com.bjfu.lincao.platform.service.AccountManagement accounts;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public WarnService(WarnMapper mapper, com.bjfu.lincao.platform.service.AccountManagement accounts) {
        this.mapper = mapper;
        this.accounts = accounts;
    }

    public PageResult<WarnDtos.RuleItem> rules(String hazardType, boolean activeOnly, int page, int size) {
        checkPage(page, size);
        int offset = (page - 1) * size;
        List<WarnMapper.RuleRow> rows = mapper.rules(emptyToNull(hazardType), activeOnly, size, offset);
        List<WarnDtos.RuleItem> items = new ArrayList<>(rows.size());
        for (WarnMapper.RuleRow row : rows) {
            items.add(new WarnDtos.RuleItem(row.getRuleId(), row.getRuleCode(), row.getRuleName(),
                    row.getOrgId(), row.getHazardType(), row.getWarnLevel(), row.getIsActive(),
                    row.getDescription(), row.getConditionCount(), row.getConditionText()));
        }
        return PageResult.of(items, mapper.countRules(emptyToNull(hazardType), activeOnly), page, size);
    }

    public PageResult<WarnDtos.RecordItem> records(String regionId, String handleStatus, String warnLevel,
                                                   String from, String to, int page, int size) {
        checkPage(page, size);
        Long rid = parseId(regionId, "regionId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<WarnMapper.RecordRow> rows = mapper.records(rid, emptyToNull(handleStatus),
                emptyToNull(warnLevel), fromTime, toTime, size, offset);
        List<WarnDtos.RecordItem> items = new ArrayList<>(rows.size());
        for (WarnMapper.RecordRow row : rows) {
            items.add(toItem(row));
        }
        return PageResult.of(items, mapper.countRecords(rid, emptyToNull(handleStatus),
                emptyToNull(warnLevel), fromTime, toTime), page, size);
    }


    /**
     * 接警 / 结案：PENDING→PROCESSING|CLOSED，PROCESSING→CLOSED。
     * 处理人必须是触发时刻该区域负责人（数据库触发器 trg_warn_record_bu 兜底校验）。
     */
    public WarnDtos.RecordDetail handle(String warnIdText, WarnDtos.HandleRequest request, String idempotencyKey) {
        long warnId = parseId(warnIdText, "warnId");
        requireWriteRole();
        if (request == null || request.handleStatus() == null) {
            throw new IllegalArgumentException("handleStatus 必填（PROCESSING 或 CLOSED）");
        }
        String status = request.handleStatus().trim().toUpperCase();
        if (!"PROCESSING".equals(status) && !"CLOSED".equals(status)) {
            throw new IllegalArgumentException("handleStatus 只支持 PROCESSING 或 CLOSED");
        }
        String result = request.handleResult() == null ? null : request.handleResult().trim();
        if ("CLOSED".equals(status)) {
            if (result == null || result.isEmpty()) {
                throw new IllegalArgumentException("结案必须填写 handleResult");
            }
            if (result.length() > 255) {
                throw new IllegalArgumentException("handleResult 最多 255 字");
            }
        }

        // 幂等：同 Key 重放直接返回详情
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (key != null && key.length() > 64) {
            throw new IllegalArgumentException("Idempotency-Key 最长 64 字符");
        }
        if (key != null && mapper.actionIdByKey(key) != null) {
            return detail(warnIdText);
        }

        com.bjfu.lincao.common.security.CurrentUser user =
                com.bjfu.lincao.common.security.UserContext.require();
        Long personId = accounts.personIdOf(Long.parseLong(user.accountId()));
        if (personId == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403",
                    "当前账号未绑定人员，无法处置预警");
        }
        // 不允许代填他人：handlerId 必须等于当前账号绑定人员
        if (request.handlerId() == null || request.handlerId().isBlank()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "handlerId 必须为当前账号绑定的人员");
        }
        if (Long.parseLong(request.handlerId().trim()) != personId) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "不允许代填他人处理预警");
        }

        WarnMapper.DetailRow current = mapper.detail(warnId);
        if (current == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "找不到该预警记录");
        }
        String from = current.getHandleStatus();
        // 状态机：PENDING→PROCESSING|CLOSED；PROCESSING→CLOSED；CLOSED 不可再动
        if ("CLOSED".equals(from)) {
            throw new BusinessException(HttpStatus.CONFLICT, "WARN_0409", "预警已结案，不能再次处理");
        }
        if ("PROCESSING".equals(from) && "PROCESSING".equals(status)) {
            throw new BusinessException(HttpStatus.CONFLICT, "WARN_0409", "预警已处于处理中");
        }
        try {
            int updated = mapper.updateHandle(warnId, status, personId, result, from);
            if (updated == 0) {
                // 条件更新失败：并发下已被他人处理
                throw new BusinessException(HttpStatus.CONFLICT, "WARN_0409",
                        "预警状态已被他人更新，请刷新后重试");
            }
            mapper.insertAction(com.bjfu.lincao.common.IdGen.next(), warnId,
                    "CLOSED".equals(status) ? "CLOSE" : "HANDLE", from, status,
                    personId, Long.parseLong(user.accountId()), result, key);
        } catch (BusinessException ex) {
            throw ex;
        } catch (org.springframework.dao.DataAccessException ex) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "WARN_0422",
                    "处理失败：" + rootMessage(ex));
        }
        return detail(warnIdText);
    }

    /** 接警/结案的角色门槛：护林员、数据管理员、系统管理员（多角色按具备的业务权限放行）。 */
    private void requireWriteRole() {
        com.bjfu.lincao.common.security.CurrentUser user =
                com.bjfu.lincao.common.security.UserContext.require();
        if (!user.hasRole("RANGER") && !user.hasRole("DATA_ADMIN") && !user.hasRole("SYS_ADMIN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "WARN_0403", "当前角色无权处理预警");
        }
    }

    private String rootMessage(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null && t != t.getCause()) {
            t = t.getCause();
        }
        String msg = t.getMessage();
        return msg == null ? "数据库规则校验失败" : msg;
    }

    public WarnDtos.RecordDetail detail(String warnIdText) {
        long warnId = parseId(warnIdText, "warnId");
        WarnMapper.DetailRow row = mapper.detail(warnId);
        if (row == null) {
            // 不在可见范围与不存在同响应，避免枚举
            throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "找不到该预警记录");
        }
        int total = row.getNotifyTotal() == null ? 0 : row.getNotifyTotal();
        int acked = row.getNotifyAcked() == null ? 0 : row.getNotifyAcked();
        Double rate = total == 0 ? null : Math.round(acked * 10000.0 / total) / 100.0;
        return new WarnDtos.RecordDetail(toItem(row), parseSnapshot(row.getTriggerSnapshot()),
                ruleSnapshot(row.getRuleId()), total, acked, rate, actions(row));
    }

    public WarnDtos.NotificationList notifications(String warnIdText) {
        long warnId = parseId(warnIdText, "warnId");
        // 先确认可见（详情查不到即不可见）
        if (mapper.detail(warnId) == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "找不到该预警记录");
        }
        List<WarnMapper.NotificationRow> rows = mapper.notifications(warnId);
        List<WarnDtos.Notification> items = new ArrayList<>(rows.size());
        int acked = 0;
        for (WarnMapper.NotificationRow row : rows) {
            items.add(new WarnDtos.Notification(row.getNotifyId(), row.getWarnId(), row.getPersonId(),
                    row.getPersonName(), row.getChannel(), row.getRecvStatus(), row.getSentAt(),
                    row.getAckAt(), row.getRetryCount()));
            if ("ACKED".equals(row.getRecvStatus())) {
                acked++;
            }
        }
        return new WarnDtos.NotificationList(items, items.size(), acked);
    }

    private WarnDtos.RecordItem toItem(WarnMapper.RecordRow row) {
        return new WarnDtos.RecordItem(row.getWarnId(), row.getWarnCode(), row.getRuleId(), row.getRegionId(),
                row.getRegionName(), row.getOrgId(), row.getTriggeredAt(), row.getHazardType(),
                row.getWarnLevel(), row.getHandleStatus(), row.getHandlerId(), row.getHandlerName(),
                row.getHandledAt(), row.getHandleResult(), row.getContent());
    }

    /** 触发时使用的规则与阈值（解释"为什么触发"）。 */
    private WarnDtos.RuleSnapshot ruleSnapshot(String ruleIdText) {
        if (ruleIdText == null || ruleIdText.isBlank()) {
            return null;
        }
        long ruleId = Long.parseLong(ruleIdText);
        WarnMapper.RuleMeta meta = mapper.ruleMeta(ruleId);
        if (meta == null) {
            return null;
        }
        return new WarnDtos.RuleSnapshot(meta.getRuleId(), meta.getRuleCode(), meta.getRuleName(),
                meta.getHazardType(), meta.getWarnLevel(), mapper.conditions(ruleId));
    }

    /**
     * 当前用户对该预警可执行的动作。
     * 写接口（PATCH /warn/records/{warnId}/handle）尚未开放，因此这里恒为空数组；
     * 开放后由服务端按「角色 + 触发时刻该区域负责人」判定，前端只据此显示按钮。
     */
    private List<String> actions(WarnMapper.DetailRow row) {
        com.bjfu.lincao.common.security.CurrentUser user = com.bjfu.lincao.common.security.UserContext.get();
        if (user == null || row == null) {
            return List.of();
        }
        boolean canHandle = user.hasRole("DATA_ADMIN") || user.hasRole("SYS_ADMIN")
                || user.hasRole("RANGER");
        if (!canHandle) {
            return List.of();
        }
        String status = row.getHandleStatus();
        if ("CLOSED".equals(status)) {
            return List.of();
        }
        return "PENDING".equals(status) ? List.of("handle", "close") : List.of("close");
    }

    private JsonNode parseSnapshot(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            return null;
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
            throw new IllegalArgumentException(name + " 必须是 ISO-8601 时间，例如 2026-12-01T00:00:00Z");
        }
    }

    private String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
