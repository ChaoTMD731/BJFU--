package com.bjfu.lincao.rpt.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import com.bjfu.lincao.common.BusinessException;
import com.bjfu.lincao.common.security.UserContext;
import com.bjfu.lincao.rpt.mapper.ReportContentMapper;

@Service
public class ReportContentService {
    public record Content(String source, String note, List<String> columns, List<List<String>> rows,
                          String csv, boolean hasNext) {}
    private final ReportContentMapper reports;
    private final ObjectMapper json;
    private final Path archive;
    public ReportContentService(ReportContentMapper reports, ObjectMapper json,
                               @Value("${lincao.reports.directory:data/reports}") String directory) {
        this.reports=reports; this.json=json; this.archive=Path.of(directory).toAbsolutePath().normalize();
    }
    public Content read(long id,int page,int size) throws IOException {
        if(page<1 || size<1 || size>100) throw new IllegalArgumentException("分页参数超出范围");
        var h=reports.header(id,UserContext.require().accountId());
        if(h==null) throw new BusinessException(HttpStatus.NOT_FOUND,"RPT_0404","找不到该报告");
        if(!h.readable()) throw new BusinessException(HttpStatus.FORBIDDEN,"RPT_0403","当前角色未获得该报表的阅读授权");
        if(!"GENERATED".equals(h.status())) throw new BusinessException(HttpStatus.CONFLICT,"RPT_0409","该报告未生成或已过期");

        if(h.filePath()!=null && h.filePath().matches("data/reports/[A-Za-z0-9_-]+[.]csv")) {
            Path file=archive.resolve(Path.of(h.filePath()).getFileName());
            if(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) {
                try(var stream=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)) {
                    byte[] bytes=stream.readNBytes(4*1024*1024+1);
                    if(bytes.length>4*1024*1024) throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY,"RPT_0422","归档文件超过在线阅读上限（4 MiB）");
                    return new Content("ARCHIVE","归档 CSV 原文",List.of(),List.of(),new String(bytes,StandardCharsets.UTF_8),false);
                }
            }
        }
        long offset=(long)(page-1)*size;
        List<String> columns;
        List<String> raw;
        String note;
        switch(h.metric()) {
            case "ENV_DAILY" -> {
                columns=List.of("日期（UTC）","片区","指标","有效采样数","平均值","最低值","最高值");
                raw=reports.environment(h,offset,size+1); note="按日汇总统计周期内的有效采样。";
            }
            case "RES_STOCK" -> {
                columns=List.of("片区","资源类型","生长状态","树木数量（棵）","草地面积（公顷）");
                raw=reports.stock(h,offset,size+1); note="按截止时刻前每项资源的最后一次变动还原期末存量。";
            }
            case "WARN_COUNT" -> {
                columns=List.of("片区","灾害类型","预警级别","触发次数");
                raw=reports.warnings(h,offset,size+1); note="按触发时间汇总周期内的预警。";
            }
            case "DEVICE_ONLINE" -> {
                columns=List.of("管护单位","上报设备数","正常设备数","在线率（%）");
                raw=reports.devices(h,offset,size+1); note="按期末前有上报的设备及其最后一次状态计算。";
            }
            default -> throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY,"RPT_0422","暂不支持此统计指标");
        }
        List<List<String>> rows=new ArrayList<>();
        for(String line:raw.subList(0,Math.min(size,raw.size()))) {
            rows.add(json.readValue(line,new TypeReference<List<String>>(){}));
        }
        return new Content("RECOMPUTED","未找到归档文件，本页从数据库重新统计。"+note,columns,rows,null,raw.size()>size);
    }
}
