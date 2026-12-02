package com.bjfu.lincao.rpt.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.rpt.dto.RptDtos;

/**
 * 报表模板仓储：唯一 SQL 出口；按登录账号组织子树过滤。
 */
public interface RptTemplateMapper {

    @DataScope(column = "org_id")
    @Select("<script>"
            + "SELECT template_id, template_code, template_name, org_id, "
            + "stat_dimension, stat_metric, period_type, is_active "
            + "FROM rpt_report_template "
            + "WHERE 1 = 1 "
            + "<if test='statMetric != null and statMetric != \"\"'> AND stat_metric = #{statMetric} </if>"
            + "<if test='activeOnly'> AND is_active = 1 </if>"
            + "ORDER BY template_id LIMIT #{size} OFFSET #{offset}"
            + "</script>")
    List<RptDtos.TemplateItem> findPage(@Param("statMetric") String statMetric,
                                        @Param("activeOnly") boolean activeOnly,
                                        @Param("size") int size,
                                        @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("<script>"
            + "SELECT COUNT(*) FROM rpt_report_template WHERE 1 = 1 "
            + "<if test='statMetric != null and statMetric != \"\"'> AND stat_metric = #{statMetric} </if>"
            + "<if test='activeOnly'> AND is_active = 1 </if>"
            + "</script>")
    long count(@Param("statMetric") String statMetric, @Param("activeOnly") boolean activeOnly);
}
