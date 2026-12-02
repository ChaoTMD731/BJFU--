package com.bjfu.lincao.env.monitor.mapper;

import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.env.monitor.MonitorData;

/**
 * 监测数据仓储：全项目唯一允许写 SQL 的地方（AGENTS.md §3 规则 1）。
 * 时间区间采用半开区间 [from, to)，与 docs/db/时态数据设计约定.md §2 一致。
 * 事实表没有 org_id，故经 core_region 反查组织范围（@DataScope 的 via 用法）。
 */
public interface MonitorDataMapper {

    String SELECT_COLUMNS = "SELECT data_id, sensor_id, region_id, collect_at, metric_value, "
            + "data_status, source_type, created_at FROM env_monitor_data ";

    @DataScope(column = "region_id", via = "core_region", viaKey = "region_id")
    @Select("<script>"
            + SELECT_COLUMNS
            + "<where>"
            + "<if test='sensorId != null'> AND sensor_id = #{sensorId} </if>"
            + "<if test='regionId != null'> AND region_id = #{regionId} </if>"
            + "<if test='from != null'> AND collect_at &gt;= #{from} </if>"
            + "<if test='to != null'> AND collect_at &lt; #{to} </if>"
            + "</where>"
            + "ORDER BY collect_at DESC LIMIT #{size} OFFSET #{offset}"
            + "</script>")
    List<MonitorData> findPage(@Param("sensorId") Long sensorId,
                               @Param("regionId") Long regionId,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to,
                               @Param("size") int size,
                               @Param("offset") int offset);

    @DataScope(column = "region_id", via = "core_region", viaKey = "region_id")
    @Select("<script>"
            + "SELECT COUNT(*) FROM env_monitor_data "
            + "<where>"
            + "<if test='sensorId != null'> AND sensor_id = #{sensorId} </if>"
            + "<if test='regionId != null'> AND region_id = #{regionId} </if>"
            + "<if test='from != null'> AND collect_at &gt;= #{from} </if>"
            + "<if test='to != null'> AND collect_at &lt; #{to} </if>"
            + "</where>"
            + "</script>")
    long count(@Param("sensorId") Long sensorId,
               @Param("regionId") Long regionId,
               @Param("from") LocalDateTime from,
               @Param("to") LocalDateTime to);
}
