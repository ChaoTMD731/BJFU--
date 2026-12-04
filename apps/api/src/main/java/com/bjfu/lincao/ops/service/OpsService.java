package com.bjfu.lincao.ops.service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.Idempotency;
import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.ops.dto.OpsDtos;
import com.bjfu.lincao.ops.mapper.OpsMapper;

/**
 * 设备运维只读服务：状态时间线、离线设备、维护履历。
 * "离线"以 v_ops_offline_device 为准（最后一次上报超过阈值），不在应用层重算。
 */
@Service
public class OpsService {

    private static final int MAX_SIZE = 100;

    private final OpsMapper mapper;
    private final com.bjfu.lincao.platform.service.AccountManagement accounts;

    public OpsService(OpsMapper mapper, com.bjfu.lincao.platform.service.AccountManagement accounts) {
        this.mapper = mapper;
        this.accounts = accounts;
    }

    /**
     * 登记巡检/维修：beforeStatus 省略时按"开始时刻的最近一条状态"自动回填。
     * 同一设备同一开始时刻唯一（防重复派工）。
     */
    @org.springframework.transaction.annotation.Transactional
    public record CreateResult(OpsDtos.Maintenance record, boolean created) {
    }

    public CreateResult createMaintenance(OpsDtos.MaintenanceCreate request, String idempotencyKey) {
        CurrentUser currentUser = UserContext.require();
        long currentAccountId = Long.parseLong(currentUser.accountId());
        String clientKey = idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey.trim();
        if (clientKey != null && clientKey.length() > 64) {
            throw new IllegalArgumentException("Idempotency-Key 最长 64 字符");
        }
        String scopeKey = clientKey == null ? null
                : Idempotency.scope(currentAccountId, "MAINTENANCE",
                    request == null ? "" : String.valueOf(request.deviceId()), clientKey);
        String contentHash = Idempotency.content(request == null ? null : request.deviceId(),
                request == null ? null : request.maintenanceType(),
                request == null ? null : request.startedAt(),
                request == null ? null : request.content(),
                request == null ? null : request.beforeStatus(),
                request == null ? null : request.afterStatus(),
                request == null ? null : request.result(),
                request == null || request.cost() == null ? null : request.cost().toPlainString());
        if (scopeKey != null) {
            OpsMapper.IdemRow existed = mapper.maintenanceByScope(scopeKey);
            if (existed != null) {
                if (!contentHash.equals(existed.getRequestHash())) {
                    throw new BusinessException(HttpStatus.CONFLICT, "OPS_0409",
                            "同一 Idempotency-Key 的请求内容与首次不一致");
                }
                return new CreateResult(findMaintenance(Long.parseLong(existed.getMaintenanceId())), false);
            }
        }
        if (request == null || request.deviceId() == null || request.deviceId().isBlank()) {
            throw new IllegalArgumentException("deviceId 必填");
        }
        long deviceId = parseId(request.deviceId(), "deviceId");
        String type = request.maintenanceType() == null ? null : request.maintenanceType().trim().toUpperCase();
        if (!"INSPECT".equals(type) && !"REPAIR".equals(type) && !"REPLACE".equals(type)) {
            throw new IllegalArgumentException("maintenanceType 只支持 INSPECT / REPAIR / REPLACE");
        }
        LocalDateTime startedAt = parseUtc(request.startedAt(), "startedAt");
        if (startedAt == null) {
            throw new IllegalArgumentException("startedAt 必填（ISO-8601 UTC）");
        }
        String content = request.content() == null ? "" : request.content().trim();
        if (content.isEmpty() || content.length() > 500) {
            throw new IllegalArgumentException("content 必填且不超过 500 字");
        }
        long maintainerId = parseId(request.maintainerId(), "maintainerId");
        Long myPerson = accounts.personIdOf(currentAccountId);
        if (myPerson == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "当前账号未绑定人员，无法登记维护");
        }
        if (myPerson != maintainerId) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "不允许代填他人登记维护");
        }
        if (mapper.countDevice(deviceId,
                com.bjfu.lincao.common.security.UserContext.require().orgPath()) == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "OPS_0404", "找不到该设备");
        }
        Integer virtual = mapper.deviceVirtual(deviceId);
        if (virtual != null && virtual == 1) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "OPS_0422",
                    "虚拟设备不支持登记维护（无现场实体）");
        }
        if (mapper.countDeviceStart(deviceId, startedAt) > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "OPS_0409",
                    "同一设备同一开始时刻已有维护记录，请勿重复派工");
        }
        String historical = mapper.statusAt(deviceId, startedAt);
        String before = emptyToNull(request.beforeStatus());
        if (before != null && historical != null && !before.equals(historical)) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "OPS_0422",
                    "beforeStatus 与开始时刻的历史状态不符（历史为 " + historical + "）");
        }
        if (before == null) {
            before = historical;
        }
        String after = emptyToNull(request.afterStatus());
        String result = request.result() == null || request.result().isBlank()
                ? "DONE" : request.result().trim().toUpperCase();
        if (!"DONE".equals(result) && !"PARTIAL".equals(result) && !"FAILED".equals(result)) {
            throw new IllegalArgumentException("result 只支持 DONE / PARTIAL / FAILED");
        }
        if ("REPLACE".equals(type) && after == null) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "OPS_0422",
                    "更换（REPLACE）必须给出 afterStatus（更换后的状态）");
        }
        mapper.bumpMntSequence();
        Long seq = mapper.mntSequence();
        String code = "MNT-" + startedAt.format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"))
                + "-" + String.format("%05d", seq == null ? 1 : seq);
        long newId = com.bjfu.lincao.common.IdGen.next();
        try {
            mapper.insertMaintenance(newId, scopeKey, contentHash, code, deviceId, type,
                    parseUtc(request.plannedAt(), "plannedAt"), startedAt,
                    parseUtc(request.finishedAt(), "finishedAt"), maintainerId,
                    before, after, content, result, request.cost());
        } catch (org.springframework.dao.DataAccessException ex) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "OPS_0422",
                    "维护记录校验失败：" + rootMessage(ex));
        }
        return new CreateResult(findMaintenance(newId), true);
    }

    /** 读取单条维护记录（内部用，返回与列表同结构）。 */
    public OpsDtos.Maintenance findMaintenance(long maintenanceId) {
        return mapper.maintenanceById(maintenanceId);
    }

    private String rootMessage(Throwable ex) {
        Throwable t = ex;
        while (t.getCause() != null && t != t.getCause()) {
            t = t.getCause();
        }
        String msg = t.getMessage();
        return msg == null ? "数据库规则校验失败" : msg;
    }

    /** 角色校验：RANGER / DATA_ADMIN / SYS_ADMIN 可登记。 */
    public void requireWriteRole() {
        com.bjfu.lincao.common.security.CurrentUser user =
                com.bjfu.lincao.common.security.UserContext.require();
        if (!user.hasRole("RANGER") && !user.hasRole("DATA_ADMIN") && !user.hasRole("SYS_ADMIN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "OPS_0403", "当前角色无权登记维护");
        }
    }

    public PageResult<OpsDtos.DeviceStatus> statuses(String deviceIdText, String from, String to,
                                                     int page, int size) {
        checkPage(page, size);
        long deviceId = parseId(deviceIdText, "deviceId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime == null && toTime == null) {
            // 未填时间窗：默认最近 24 小时（UTC 整点对齐），避免一次拉全量历史
            toTime = LocalDateTime.now(ZoneOffset.UTC).withMinute(0).withSecond(0).withNano(0).plusHours(1);
            fromTime = toTime.minusHours(24);
        }
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<OpsDtos.DeviceStatus> items = mapper.statuses(deviceId, fromTime, toTime, size, offset);
        if (items.isEmpty() && mapper.countStatuses(deviceId, fromTime, toTime) == 0) {
            // 设备不存在 / 不在可见范围 / 该区间无状态：统一 404，避免用空列表泄露设备是否存在
            throw new BusinessException(HttpStatus.NOT_FOUND, "OPS_0404", "找不到该设备的状态记录");
        }
        return PageResult.of(items, mapper.countStatuses(deviceId, fromTime, toTime), page, size);
    }

    public List<OpsDtos.OfflineDevice> offlineDevices() {
        return mapper.offlineDevices();
    }

    public PageResult<OpsDtos.Maintenance> maintenances(String deviceId, String maintenanceType,
                                                        String from, String to, int page, int size) {
        checkPage(page, size);
        Long did = parseIdOrNull(deviceId, "deviceId");
        LocalDateTime fromTime = parseUtc(from, "from");
        LocalDateTime toTime = parseUtc(to, "to");
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new IllegalArgumentException("from 必须早于 to（半开区间 [from, to)）");
        }
        int offset = (page - 1) * size;
        List<OpsDtos.Maintenance> items = mapper.maintenances(did, emptyToNull(maintenanceType),
                fromTime, toTime, size, offset);
        long total = mapper.countMaintenances(did, emptyToNull(maintenanceType), fromTime, toTime);
        return PageResult.of(items, total, page, size);
    }

    private void checkPage(int page, int size) {
        if (page < 1) {
            throw new IllegalArgumentException("page 必须 >= 1");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size 必须在 1.." + MAX_SIZE + " 之间");
        }
    }

    private long parseId(String raw, String name) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(name + " 必填");
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须是数字字符串");
        }
    }

    private Long parseIdOrNull(String raw, String name) {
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
