package com.bjfu.lincao.rpt.web;

import java.io.IOException;
import org.springframework.web.bind.annotation.*;
import com.bjfu.lincao.rpt.service.ReportContentService;

@RestController
@RequestMapping("/api/v1/rpt/reports")
public class ReportContentController {
    private final ReportContentService content;
    public ReportContentController(ReportContentService content) { this.content=content; }

    @GetMapping("/{reportId}/content")
    public ReportContentService.Content read(@PathVariable String reportId,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="50") int size) throws IOException {
        return content.read(Long.parseLong(reportId),page,size);
    }
}
