package com.bjfu.lincao.res.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashSet;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.IdGen;
import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.res.dto.ResRequestDtos;
import com.bjfu.lincao.res.mapper.ResRequestMapper;

/**
 * 资源变更申请与审批（完整审批链，需求 §3）。
 *
 * 状态机：PENDING_REVIEW →（APPROVED | REJECTED），终态不可再变。
 * 提交只写申请与快照；通过时同一事务更新台账 + 追加流水；退回不改台账。
 */
@Service
public class ResRequestService {

    private static final List<String> GROWTH_ORDER = List.of("SEEDLING", "GROWING", "MATURE");

    private final ResRequestMapper mapper;

    public ResRequestService(ResRequestMapper mapper) {
        this.mapper = mapper;
    }

    /** 提交申请：首次 201，同 Idempotency-Key 重放 200（调用方据 created 决定状态码）。 */
    @Transactional
    public SubmitResult submit(ResRequestDtos.CreateRequest request, String idempotencyKey) {
        requireSubmitRole();
        List<Long> ids = parseIds(request == null ? null : request.resourceIds());
        String target = validGrowth(request == null ? null : request.growthStatus());
        String reason = request == null || request.reason() == null ? "" : request.reason().trim();
        if (reason.length() < 2 || reason.length() > 255) {
            throw new IllegalArgumentException("reason 长度必须在 2..255");
        }

        String clientKey = blankToNull(idempotencyKey);
        if (clientKey != null && clientKey.length() > 64) {
            throw new IllegalArgumentException("Idempotency-Key 最长 64 字符");
        }
        CurrentUser submitter = UserContext.require();
        long submitterAccountId = Long.parseLong(submitter.accountId());
        String sortedIds = ids.stream().sorted().map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
        String scopeKey = clientKey == null ? null
                : com.bjfu.lincao.common.Idempotency.scope(submitterAccountId, "RES_SUBMIT", "res", clientKey);
        String contentHash = com.bjfu.lincao.common.Idempotency.content(sortedIds, target, reason);
        if (scopeKey != null) {
            ResRequestMapper.IdemRow existing = mapper.requestByScope(scopeKey);
            if (existing != null) {
                if (!contentHash.equals(existing.getRequestHash())) {
                    throw new BusinessException(HttpStatus.CONFLICT, "RES_0409",
                            "同一 Idempotency-Key 的请求内容与首次不一致");
                }
                return new SubmitResult(detail(String.valueOf(existing.getRequestId())), false);
            }
        }

        CurrentUser user = submitter;
        long accountId = submitterAccountId;
        Long personId = mapper.personOfAccount(accountId);
        if (personId == null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "当前账号未绑定人员，无法提交申请");
        }

        List<ResRequestMapper.ResourceRow> rows = new ArrayList<>();
        Long orgId = null;
        for (Long id : ids) {
            ResRequestMapper.ResourceRow row = mapper.lockResource(id, user.orgPath());
            if (row == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "RES_0404",
                        "资源不存在或不在写入范围：" + id);
            }
            if (orgId == null) {
                orgId = Long.parseLong(row.getOrgId());
            } else if (!orgId.equals(Long.parseLong(row.getOrgId()))) {
                throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "RES_0422",
                        "本批资源跨组织，不能放在同一张申请里");
            }
            String before = row.getGrowthStatus();
            if (before.equals(target)) {
                throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "RES_0422",
                        "资源 " + row.getResourceCode() + " 当前状态已等于目标状态");
            }
            if (!adjacentForward(before, target)) {
                throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "RES_0422",
                        "资源 " + row.getResourceCode() + " 只允许 SEEDLING→GROWING→MATURE 的相邻流转，不允许跳级或回退");
            }
            rows.add(row);
        }

        mapper.bumpReqSequence();
        Long seq = mapper.reqSequence();
        String code = "REQ-" + java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"))
                + "-" + String.format("%05d", seq == null ? 1 : seq);
        long requestId = IdGen.next();
        mapper.insertRequest(requestId, code, orgId, target, reason, ids.size(),
                accountId, personId, scopeKey, contentHash);
        for (ResRequestMapper.ResourceRow row : rows) {
            mapper.insertItem(requestId, Long.parseLong(row.getResourceId()), row.getResourceCode(),
                    row.getSpeciesName(), Long.parseLong(row.getRegionId()),
                    Long.parseLong(row.getOrgId()), row.getGrowthStatus(), target);
        }
        return new SubmitResult(detail(String.valueOf(requestId)), true);
    }

    public record SubmitResult(ResRequestDtos.Detail detail, boolean created) {
    }

    /** 列表：view=MINE 本人申请；INBOX 组织子树内（缺省只看待审核）。 */
    public com.bjfu.lincao.common.PageResult<ResRequestDtos.Summary> list(
            String view, String status, int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new IllegalArgumentException("分页参数超出范围");
        }
        boolean mine = "MINE".equalsIgnoreCase(view == null ? "" : view.trim());
        if (!mine && !UserContext.require().hasRole("DATA_ADMIN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "RES_0403", "仅数据管理员可以查看待审核队列");
        }
        String state = blankToNull(status);
        if (!mine && state == null) {
            state = "PENDING_REVIEW";
        }
        CurrentUser user = UserContext.require();
        long accountId = Long.parseLong(user.accountId());
        int offset = (page - 1) * size;
        List<ResRequestMapper.RequestRow> rows =
                mapper.page(mine, accountId, user.orgPath(), state, size, offset);
        long total = mapper.count(mine, accountId, user.orgPath(), state);
        List<ResRequestDtos.Summary> items = new ArrayList<>(rows.size());
        for (ResRequestMapper.RequestRow row : rows) {
            items.add(summary(row, accountId, user));
        }
        return com.bjfu.lincao.common.PageResult.of(items, total, page, size);
    }

    public ResRequestDtos.Detail detail(String requestIdText) {
        long requestId = parseId(requestIdText, "requestId");
        ResRequestMapper.RequestRow row = mapper.find(requestId);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "RES_0404", "找不到该申请");
        }
        CurrentUser user = UserContext.require();
        long accountId = Long.parseLong(user.accountId());
        if (!visible(row, accountId, user)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "RES_0404", "找不到该申请");
        }
        List<ResRequestDtos.Item> items = new ArrayList<>();
        for (ResRequestMapper.ItemRow item : mapper.items(requestId)) {
            items.add(new ResRequestDtos.Item(item.getResourceId(), item.getResourceCode(),
                    item.getSpeciesName(), item.getRegionId(), item.getRegionName(),
                    item.getBeforeGrowth(), item.getAfterGrowth(), item.getQuantity(), item.getAreaHa()));
        }
        return new ResRequestDtos.Detail(summary(row, accountId, user), items);
    }

    /** 审核：APPROVE 才写台账与流水；REJECT 只改申请。 */
    @Transactional
    public ResRequestDtos.Detail review(String requestIdText, ResRequestDtos.ReviewRequest request) {
        requireReviewRole();
        long requestId = parseId(requestIdText, "requestId");
        if (request == null || request.decision() == null) {
            throw new IllegalArgumentException("decision 必填（APPROVE 或 REJECT）");
        }
        String decision = request.decision().trim().toUpperCase();
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw new IllegalArgumentException("decision 只支持 APPROVE 或 REJECT");
        }
        String reason = request.reason() == null ? null : request.reason().trim();
        if ("REJECT".equals(decision) && (reason == null || reason.isEmpty())) {
            throw new IllegalArgumentException("退回必须填写原因");
        }
        if (reason != null && reason.length() > 255) {
            throw new IllegalArgumentException("原因最多 255 字");
        }
        if (request.version() == null) {
            throw new IllegalArgumentException("version 必填（乐观并发校验）");
        }

        CurrentUser user = UserContext.require();
        long accountId = Long.parseLong(user.accountId());
        ResRequestMapper.RequestRow row = mapper.lock(requestId);
        if (row == null || !orgInScope(row.getOrgId(), user.orgPath())) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "RES_0404", "找不到该申请");
        }
        if ("APPROVED".equals(row.getStatus()) || "REJECTED".equals(row.getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "RES_0409", "该申请已处理，不能重复审核");
        }
        if (row.getSubmittedBy() != null && row.getSubmittedBy() == accountId) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AUTH_0403", "不能审核本人提交的申请");
        }
        if (!row.getVersion().equals(request.version())) {
            throw new BusinessException(HttpStatus.CONFLICT, "RES_0409",
                    "申请已被更新（版本不一致），请刷新后重试");
        }

        Long personId = mapper.personOfAccount(accountId);
        if ("REJECT".equals(decision)) {
            int n = mapper.reject(requestId, row.getVersion(), accountId, personId, reason);
            if (n == 0) {
                throw new BusinessException(HttpStatus.CONFLICT, "RES_0409", "申请状态已变化，请刷新后重试");
            }
            return detail(requestIdText);
        }

        // APPROVE：逐条重新校验快照，再更新台账 + 追加流水
        String batchId = "REQ-" + requestId;
        List<ResRequestMapper.ItemRow> items = mapper.items(requestId);
        int applied = 0;
        for (ResRequestMapper.ItemRow item : items) {
            ResRequestMapper.ResourceRow resource =
                    mapper.lockResource(Long.parseLong(item.getResourceId()), user.orgPath());
            if (resource == null || !resource.getGrowthStatus().equals(item.getBeforeGrowth())
                    || !resource.getRegionId().equals(item.getRegionId())) {
                throw new BusinessException(HttpStatus.CONFLICT, "RES_0409",
                        "资源 " + item.getResourceCode() + " 的状态或归属已变化，请退回过时申请");
            }
            mapper.updateGrowth(Long.parseLong(item.getResourceId()), item.getAfterGrowth());
            mapper.insertChange(IdGen.next(), Long.parseLong(item.getResourceId()),
                    Long.parseLong(resource.getOrgId()), resourceTypeOf(item),
                    "审批通过：" + (item.getBeforeGrowth() + "→" + item.getAfterGrowth()),
                    resource.getQuantity(), resource.getAreaHa(),
                    item.getBeforeGrowth(), item.getAfterGrowth(),
                    Long.parseLong(resource.getRegionId()), personId == null ? 0L : personId, batchId);
            applied++;
        }
        int n = mapper.approve(requestId, row.getVersion(), accountId, personId, batchId, applied);
        if (n == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "RES_0409", "申请状态已变化，请刷新后重试");
        }
        return detail(requestIdText);
    }

    /** 资源类型取自台账（TREE/GRASS），审批写流水时用。 */
    private String resourceTypeOf(ResRequestMapper.ItemRow item) {
        return item.getQuantity() != null ? "TREE" : "GRASS";
    }

    // ---------------- 内部工具 ----------------

    private ResRequestDtos.Summary summary(ResRequestMapper.RequestRow row, long accountId, CurrentUser user) {
        ResRequestDtos.Actor submitter = new ResRequestDtos.Actor(
                String.valueOf(row.getSubmittedBy()), mapper.accountName(row.getSubmittedBy()));
        ResRequestDtos.Actor reviewer = row.getReviewedBy() == null ? null
                : new ResRequestDtos.Actor(String.valueOf(row.getReviewedBy()), mapper.accountName(row.getReviewedBy()));
        List<String> actions = actions(row, accountId, user);
        List<String> changeIds = row.getAppliedBatchId() == null ? List.of() : changeIdsOf(row.getAppliedBatchId());
        return new ResRequestDtos.Summary(String.valueOf(row.getRequestId()), row.getRequestCode(),
                String.valueOf(row.getOrgId()), row.getStatus(), row.getVersion(), row.getReason(),
                row.getGrowthStatus(), row.getItemCount(), submitter, iso(row.getSubmittedAt()),
                reviewer, iso(row.getReviewedAt()), row.getReviewReason(), iso(row.getAppliedAt()),
                row.getAppliedCount() == null ? 0 : row.getAppliedCount(), changeIds, actions);
    }

    private List<String> actions(ResRequestMapper.RequestRow row, long accountId, CurrentUser user) {
        if (!"PENDING_REVIEW".equals(row.getStatus())) {
            return List.of();
        }
        if (row.getSubmittedBy() != null && row.getSubmittedBy() == accountId) {
            return List.of();
        }
        if (!user.hasRole("DATA_ADMIN") || !orgInScope(row.getOrgId(), user.orgPath())) {
            return List.of();
        }
        return List.of("approve", "reject");
    }

    private List<String> changeIdsOf(String batchId) {
        return mapper.changeIdsOfBatch(batchId);
    }

    private boolean visible(ResRequestMapper.RequestRow row, long accountId, CurrentUser user) {
        if (row.getSubmittedBy() != null && row.getSubmittedBy() == accountId) {
            return true;
        }
        return user.hasRole("DATA_ADMIN") && orgInScope(row.getOrgId(), user.orgPath());
    }

    private boolean orgInScope(Long orgId, String orgPath) {
        return orgId != null && mapper.orgInScope(orgId, orgPath) > 0;
    }

    private void requireSubmitRole() {
        CurrentUser user = UserContext.require();
        if (!user.hasRole("RANGER") && !user.hasRole("DATA_ADMIN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "RES_0403", "当前角色无权提交变更申请");
        }
    }

    private void requireReviewRole() {
        CurrentUser user = UserContext.require();
        if (!user.hasRole("DATA_ADMIN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "RES_0403", "仅数据管理员可以审核申请");
        }
    }

    private List<Long> parseIds(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException("resourceIds 不能为空");
        }
        if (raw.size() > 100) {
            throw new IllegalArgumentException("resourceIds 最多 100 条");
        }
        Set<Long> seen = new LinkedHashSet<>();
        for (String s : raw) {
            long id = parseId(s, "resourceId");
            if (!seen.add(id)) {
                throw new IllegalArgumentException("resourceIds 存在重复：" + s);
            }
        }
        return new ArrayList<>(seen);
    }

    private String validGrowth(String raw) {
        String value = raw == null ? null : raw.trim().toUpperCase();
        if (value == null || !GROWTH_ORDER.contains(value)) {
            throw new IllegalArgumentException("growthStatus 只支持 SEEDLING / GROWING / MATURE");
        }
        return value;
    }

    private boolean adjacentForward(String before, String after) {
        int from = GROWTH_ORDER.indexOf(before);
        int to = GROWTH_ORDER.indexOf(after);
        return from >= 0 && to == from + 1;
    }

    private long parseId(String raw, String name) {
        try {
            return Long.parseLong(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(name + " 必须是数字字符串");
        }
    }

    private String iso(java.time.LocalDateTime t) {
        return t == null ? null : t.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'"));
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
