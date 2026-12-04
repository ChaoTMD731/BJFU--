package com.bjfu.lincao.rpt.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.rpt.mapper.RptDownloadMapper;

/**
 * 报表下载：按「认证 → 可见范围 → 下载授权 → 生成状态 → 文件可用」顺序校验。
 *
 * 政策（docs/db/统计分析-契约.md §10，2026-12-03 拍板）：
 * report_status = EXPIRED 一律禁止下载，管理员无旁路；状态检查先于文件检查，
 * 即使 CSV 还在磁盘上也返回 410。
 */
@Service
public class RptDownloadService {

    private static final long MAX_BYTES = 20L * 1024 * 1024;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final RptDownloadMapper mapper;
    private final Path archive;

    public RptDownloadService(RptDownloadMapper mapper,
                              @Value("${lincao.reports.directory:data/reports}") String directory) {
        this.mapper = mapper;
        this.archive = Path.of(directory).toAbsolutePath().normalize();
    }

    /** 下载结果：文件名与字节内容。 */
    public record Download(String fileName, byte[] content) {
    }

    public Download load(String reportIdText) {
        long reportId = parseId(reportIdText);
        long accountId = Long.parseLong(UserContext.require().accountId());

        // ② 可见范围（@DataScope 已在 SQL 注入组织子树；越权 = 查不到 = 404）
        RptDownloadMapper.Gate gate = mapper.gate(reportId, accountId);
        if (gate == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "RPT_0404", "找不到该报告");
        }

        // ③ 下载授权（不是"能读"就够了，必须是 can_download=1）
        if (!Boolean.TRUE.equals(gate.getDownloadable())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "RPT_0403", "当前角色未获得该报表的下载授权");
        }

        // ④ 生成状态：过期一律拒绝（管理员同规则）；失败视为未生成
        String status = gate.getReportStatus();
        if ("EXPIRED".equals(status)) {
            throw new BusinessException(HttpStatus.GONE, "RPT_0410", "报告已过期，无法下载");
        }
        if (!"GENERATED".equals(status)) {
            throw new BusinessException(HttpStatus.CONFLICT, "RPT_0409", "该报告未生成成功，无法下载");
        }

        // ⑤ 文件可用（只允许读归档目录下的直接子文件，防目录穿越）
        String filePath = gate.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            throw new BusinessException(HttpStatus.CONFLICT, "RPT_0411", "归档文件不可用");
        }
        Path file = archive.resolve(Path.of(filePath).getFileName()).normalize();
        if (!file.startsWith(archive) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new BusinessException(HttpStatus.CONFLICT, "RPT_0411", "归档文件不可用");
        }
        byte[] content;
        try {
            long size = Files.size(file);
            if (size <= 0 || size > MAX_BYTES) {
                throw new BusinessException(HttpStatus.CONFLICT, "RPT_0411", "归档文件不可用");
            }
            content = Files.readAllBytes(file);
        } catch (IOException ex) {
            throw new BusinessException(HttpStatus.CONFLICT, "RPT_0411", "归档文件不可用");
        }

        return new Download(fileName(gate), content);
    }

    /** RPT-<templateCode>_<yyyyMMdd>_<yyyyMMdd>.csv（全 ASCII，避免中文名兼容问题）。 */
    private String fileName(RptDownloadMapper.Gate gate) {
        String code = gate.getTemplateCode() == null ? "REPORT" : gate.getTemplateCode();
        return code + "_" + gate.getPeriodStart().format(DAY) + "_" + gate.getPeriodEnd().format(DAY) + ".csv";
    }

    private long parseId(String raw) {
        try {
            return Long.parseLong(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ex) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "RPT_0404", "找不到该报告");
        }
    }
}
