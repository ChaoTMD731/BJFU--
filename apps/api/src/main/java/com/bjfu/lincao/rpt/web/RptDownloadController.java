package com.bjfu.lincao.rpt.web;

import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bjfu.lincao.rpt.service.RptDownloadService;

@RestController
@RequestMapping("/api/v1/rpt/reports")
public class RptDownloadController {

    private final RptDownloadService service;

    public RptDownloadController(RptDownloadService service) {
        this.service = service;
    }

    /** 归档报表下载。过期报告返回 410（管理员同规则），见契约 §10。 */
    @GetMapping("/{reportId}/download")
    public ResponseEntity<byte[]> download(@PathVariable String reportId) {
        RptDownloadService.Download download = service.load(reportId);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.fileName(), StandardCharsets.US_ASCII)
                .build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Report-Id", reportId)
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .contentLength(download.content().length)
                .body(download.content());
    }
}
