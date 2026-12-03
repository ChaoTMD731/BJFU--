package com.bjfu.lincao.rpt.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;
import com.bjfu.lincao.common.datascope.DataScope;

public interface ReportContentMapper {
    record Header(String metric, String status, String rootPath, LocalDateTime start,
                  LocalDateTime end, String filePath, boolean readable) {}

    @DataScope(column="r.org_id")
    @Select("SELECT t.stat_metric,r.report_status,o.org_path,r.period_start,r.period_end,r.file_path, "
        + "(g.account_id IS NOT NULL) FROM rpt_report r JOIN rpt_report_template t ON t.template_id=r.template_id "
        + "JOIN core_org o ON o.org_id=r.org_id LEFT JOIN v_rpt_template_reader g "
        + "ON g.template_id=t.template_id AND g.account_id=#{reader} WHERE r.report_id=#{id}")
    Header header(@Param("id") long id,@Param("reader") String reader);

    String SCOPE = " AND o.org_path LIKE CONCAT(#{h.rootPath},'%') ";
    String PAGE = " LIMIT #{limit} OFFSET #{offset}";
    @DataScope(column="o.org_id")
    @Select("SELECT JSON_ARRAY(DATE_FORMAT(MIN(m.collect_at),'%Y-%m-%d'),r.region_name,s.metric_type,COUNT(*),"
        + "ROUND(AVG(m.metric_value),2),MIN(m.metric_value),MAX(m.metric_value)) FROM env_monitor_data m "
        + "JOIN core_sensor s ON s.sensor_id=m.sensor_id JOIN core_region r ON r.region_id=m.region_id "
        + "JOIN core_org o ON o.org_id=r.org_id WHERE m.data_status='VALID' "
        + "AND m.collect_at>=#{h.start} AND m.collect_at<#{h.end}" + SCOPE
        + "GROUP BY DATE_FORMAT(m.collect_at,'%Y-%m-%d'),r.region_id,r.region_name,s.metric_type "
        + "ORDER BY DATE_FORMAT(m.collect_at,'%Y-%m-%d'),r.region_id,s.metric_type" + PAGE)
    List<String> environment(@Param("h") Header h,@Param("offset") long offset,@Param("limit") int limit);

    @DataScope(column="o.org_id")
    @Select("SELECT JSON_ARRAY(r.region_name,w.hazard_type,w.warn_level,COUNT(*)) FROM warn_record w "
        + "JOIN core_region r ON r.region_id=w.region_id JOIN core_org o ON o.org_id=w.org_id "
        + "WHERE w.triggered_at>=#{h.start} AND w.triggered_at<#{h.end}" + SCOPE
        + "GROUP BY r.region_id,r.region_name,w.hazard_type,w.warn_level ORDER BY r.region_id,w.hazard_type,w.warn_level" + PAGE)
    List<String> warnings(@Param("h") Header h,@Param("offset") long offset,@Param("limit") int limit);

    @DataScope(column="o.org_id")
    @Select("SELECT JSON_ARRAY(r.region_name,c.resource_type,c.growth_after,SUM(c.quantity_after),SUM(c.area_after_ha)) "
        + "FROM res_resource_change c JOIN core_region r ON r.region_id=c.region_after JOIN core_org o ON o.org_id=r.org_id "
        + "WHERE c.changed_at<#{h.end} AND NOT EXISTS (SELECT 1 FROM res_resource_change n WHERE n.resource_id=c.resource_id "
        + "AND n.changed_at<#{h.end} AND (n.changed_at,n.change_id)>(c.changed_at,c.change_id))" + SCOPE
        + "GROUP BY r.region_id,r.region_name,c.resource_type,c.growth_after ORDER BY r.region_id,c.resource_type,c.growth_after" + PAGE)
    List<String> stock(@Param("h") Header h,@Param("offset") long offset,@Param("limit") int limit);

    @DataScope(column="o.org_id")
    @Select("SELECT JSON_ARRAY(o.org_name,COUNT(*),SUM(s.run_status='NORMAL'),ROUND(100*AVG(s.run_status='NORMAL'),2)) "
        + "FROM ops_device_status s JOIN core_region r ON r.region_id=s.region_id JOIN core_org o ON o.org_id=r.org_id "
        + "WHERE s.collect_at<#{h.end} AND NOT EXISTS (SELECT 1 FROM ops_device_status n WHERE n.device_id=s.device_id "
        + "AND n.collect_at<#{h.end} AND n.collect_at>s.collect_at)" + SCOPE
        + "GROUP BY o.org_id,o.org_name ORDER BY o.org_id" + PAGE)
    List<String> devices(@Param("h") Header h,@Param("offset") long offset,@Param("limit") int limit);
}
