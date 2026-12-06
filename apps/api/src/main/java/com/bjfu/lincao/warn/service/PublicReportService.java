package com.bjfu.lincao.warn.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.IdGen;
import com.bjfu.lincao.common.PageResult;
import com.bjfu.lincao.common.security.CurrentUser;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.platform.service.AccountManagement;
import com.bjfu.lincao.warn.dto.PublicReportDtos;
import com.bjfu.lincao.warn.mapper.PublicReportMapper;

/**
 * 公众异常反馈：提交 → 管理员核实（接受/退回）→ 状态可查。
 * 转预警（CONVERTED）留到下一轮，本服务只做 ACCEPT/REJECT。
 */
@Service
public class PublicReportService {

    private static final List<String> TYPES = List.of("FIRE", "PEST", "ILLEGAL", "OTHER");

    private final PublicReportMapper mapper;
    private final AccountManagement accounts;

    public PublicReportService(PublicReportMapper mapper, AccountManagement accounts) {
        this.mapper = mapper;
        this.accounts = accounts;
    }

    @Transactional
    public PublicReportDtos.Item submit(PublicReportDtos.SubmitRequest request) {
        CurrentUser user = UserContext.require();
        // 本轮口径：公众账号登录后提交（对外可匿名填写姓名/电话，但必须是有 PUBLIC 角色的账号）
        if (!user.hasRole("PUBLIC")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "WARN_0403", "仅公众账号可以提交异常反馈");
        }
        long submitterAccountId = Long.parseLong(user.accountId());
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        String type = request.reportType() == null ? null : request.reportType().trim().toUpperCase();
        if (type == null || !TYPES.contains(type)) {
            throw new IllegalArgumentException("reportType 只支持 FIRE / PEST / ILLEGAL / OTHER");
        }
        String description = request.description() == null ? "" : request.description().trim();
        if (description.isEmpty() || description.length() > 500) {
            throw new IllegalArgumentException("description 必填且不超过 500 字");
        }
        Long regionId = parseId(request.regionId(), "regionId");
        long orgId;
        if (regionId != null) {
            Long regionOrg = mapper.regionOrg(regionId);
            if (regionOrg == null) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "片区不存在");
            }
            orgId = regionOrg;
        } else {
            orgId = user.orgId();
        }
        BigDecimal longitude = request.longitude();
        BigDecimal latitude = request.latitude();
        if ((longitude == null) != (latitude == null)) {
            throw new IllegalArgumentException("经纬度必须同时提供或同时为空");
        }
        if (longitude != null && (longitude.abs().doubleValue() > 180 || latitude.abs().doubleValue() > 90)) {
            throw new IllegalArgumentException("经纬度超出合法范围");
        }

        mapper.bumpPubSequence();
        Long seq = mapper.pubSequence();
        String code = "PUB-" + java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"))
                + "-" + String.format("%05d", seq == null ? 1 : seq);
        long reportId = IdGen.next();
        mapper.insert(reportId, code, orgId, submitterAccountId, emptyToNull(request.reporterName()),
                emptyToNull(request.reporterPhone()), regionId, longitude, latitude, type, description);
        return toItem(detailRow(reportId));
    }

    public PageResult<PublicReportDtos.Item> list(String status, String reportType, int page, int size) {
        requireReviewer();
        if (page < 1 || size < 1 || size > 100) {
            throw new IllegalArgumentException("分页参数超出范围");
        }
        String state = status == null || status.isBlank() ? "PENDING" : status.trim().toUpperCase();
        if (!List.of("PENDING", "ACCEPTED", "REJECTED", "CONVERTED").contains(state)) {
            throw new IllegalArgumentException("status 只支持 PENDING / ACCEPTED / REJECTED / CONVERTED");
        }
        int offset = (page - 1) * size;
        String type = reportType == null ? null : reportType.trim().toUpperCase();
        if (type != null && !TYPES.contains(type)) {
            throw new IllegalArgumentException("reportType 只支持 FIRE / PEST / ILLEGAL / OTHER");
        }
        List<PublicReportMapper.Row> rows = mapper.page(state, type, size, offset);
        List<PublicReportDtos.Item> items = new ArrayList<>(rows.size());
        for (PublicReportMapper.Row row : rows) {
            items.add(toItem(row));
        }
        return PageResult.of(items, mapper.count(state, type), page, size);
    }

    public PublicReportDtos.Item detail(String reportIdText) {
        long reportId = parseId(reportIdText, "reportId");
        PublicReportMapper.Row row = detailRow(reportId);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "找不到该反馈");
        }
        CurrentUser user = UserContext.require();
        boolean mine = row.getSubmittedAccountId() != null
                && row.getSubmittedAccountId().equals(user.accountId());
        if (!mine && !user.hasRole("DATA_ADMIN")) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "找不到该反馈");
        }
        return toItem(row);
    }

    public PublicReportDtos.Item review(String reportIdText, PublicReportDtos.ReviewRequest request) {
        requireReviewer();
        long reportId = parseId(reportIdText, "reportId");
        if (request == null || request.decision() == null) {
            throw new IllegalArgumentException("decision 必填（ACCEPT 或 REJECT）");
        }
        String decision = request.decision().trim().toUpperCase();
        if (!"ACCEPT".equals(decision) && !"REJECT".equals(decision)) {
            throw new IllegalArgumentException("decision 只支持 ACCEPT 或 REJECT");
        }
        String reason = request.reason() == null ? null : request.reason().trim();
        if ("REJECT".equals(decision) && (reason == null || reason.isEmpty())) {
            throw new IllegalArgumentException("退回必须填写原因");
        }
        if (reason != null && reason.length() > 255) {
            throw new IllegalArgumentException("原因最多 255 字");
        }
        PublicReportMapper.Row row = detailRow(reportId);
        if (row == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "WARN_0404", "找不到该反馈");
        }
        if (!"PENDING".equals(row.getReportStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "WARN_0409", "该反馈已核实，不能重复处理");
        }
        Long personId = accounts.personIdOf(Long.parseLong(UserContext.require().accountId()));
        String status = "ACCEPT".equals(decision) ? "ACCEPTED" : "REJECTED";
        int updated = mapper.review(reportId, status, personId == null ? 0L : personId, reason);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "WARN_0409", "该反馈已被他人处理");
        }
        return toItem(detailRow(reportId));
    }

    private PublicReportMapper.Row detailRow(long reportId) {
        return mapper.detail(reportId);
    }

    private PublicReportDtos.Item toItem(PublicReportMapper.Row row) {
        List<String> actions = new ArrayList<>();
        CurrentUser user = UserContext.get();
        if (user != null && user.hasRole("DATA_ADMIN") && "PENDING".equals(row.getReportStatus())) {
            actions.add("accept");
            actions.add("reject");
        }
        return new PublicReportDtos.Item(row.getReportId(), row.getReportCode(), row.getOrgId(),
                row.getReporterName(), row.getReporterPhone(), row.getRegionId(), row.getRegionName(),
                row.getLongitude(), row.getLatitude(), row.getReportType(), row.getDescription(),
                row.getReportStatus(), row.getConvertedWarnId(), row.getReviewedBy(),
                row.getReviewedByName(), row.getReviewedAt(), row.getReviewNote(), row.getCreatedAt(),
                actions);
    }

    private void requireReviewer() {
        CurrentUser user = UserContext.require();
        if (!user.hasRole("DATA_ADMIN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "WARN_0403", "仅数据管理员可以核实公众反馈");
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

    private String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
