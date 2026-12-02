package com.bjfu.lincao.rpt.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.rpt.dto.RptDtos;

/**
 * 报表生成记录仓储：唯一 SQL 出口；按组织子树过滤。
 * 时间区间半开 [from, to)。
 */
public interface RptReportMapper {

    @DataScope(column = "r.org_id")
    @Select("<script>"
            + "SELECT r.report_id, r.template_id, t.template_name, r.org_id, "
            + "DATE_FORMAT(r.period_start, '%Y-%m-%dT%H:%i:%sZ') AS period_start, "
            + "DATE_FORMAT(r.period_end,   '%Y-%m-%dT%H:%i:%sZ') AS period_end, "
            + "r.trigger_mode, r.file_path, r.row_count, r.report_status, (g.account_id IS NOT NULL) AS can_read "
            + "FROM rpt_report r JOIN rpt_report_template t ON t.template_id = r.template_id "
            + "LEFT JOIN v_rpt_template_reader g ON g.template_id=r.template_id AND g.account_id=#{reader} "
            + "<where>"
            + "<if test='templateId != null'> AND r.template_id = #{templateId} </if>"
            + "<if test='from != null'> AND r.period_start &gt;= #{from} </if>"
            + "<if test='to != null'> AND r.period_end &lt;= #{to} </if>"
            + "</where>"
            + "ORDER BY r.generated_at DESC LIMIT #{size} OFFSET #{offset}"
            + "</script>")
    List<RptDtos.ReportItem> findPage(@Param("reader") String reader, @Param("templateId") Long templateId,
                                      @Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to,
                                      @Param("size") int size,
                                      @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("<script>"
            + "SELECT COUNT(*) FROM rpt_report "
            + "<where>"
            + "<if test='templateId != null'> AND template_id = #{templateId} </if>"
            + "<if test='from != null'> AND period_start &gt;= #{from} </if>"
            + "<if test='to != null'> AND period_end &lt;= #{to} </if>"
            + "</where>"
            + "</script>")
    long count(@Param("templateId") Long templateId,
               @Param("from") LocalDateTime from,
               @Param("to") LocalDateTime to);
}
