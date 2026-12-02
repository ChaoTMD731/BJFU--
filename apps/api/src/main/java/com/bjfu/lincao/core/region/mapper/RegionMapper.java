package com.bjfu.lincao.core.region.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.core.region.Region;

/**
 * 区域仓储：全项目唯一允许写 SQL 的地方（AGENTS.md §3 规则 1）。
 * 两个方法都必须带 @DataScope：只返回登录账号组织子树内的区域。
 */
public interface RegionMapper {

    String SELECT_COLUMNS = "SELECT region_id, region_code, region_name, region_type, org_id, "
            + "longitude, latitude, area_ha, is_active, created_at, updated_at FROM core_region ";

    @DataScope(column = "org_id")
    @Select("<script>"
            + SELECT_COLUMNS
            + "WHERE is_active = 1 "
            + "<if test='regionType != null and regionType != \"\"'> AND region_type = #{regionType} </if>"
            + "<if test='keyword != null and keyword != \"\"'> AND region_name LIKE CONCAT('%', #{keyword}, '%') </if>"
            + "ORDER BY region_id LIMIT #{size} OFFSET #{offset}"
            + "</script>")
    List<Region> findPage(@Param("regionType") String regionType,
                          @Param("keyword") String keyword,
                          @Param("size") int size,
                          @Param("offset") int offset);

    @DataScope(column = "org_id")
    @Select("<script>"
            + "SELECT COUNT(*) FROM core_region WHERE is_active = 1 "
            + "<if test='regionType != null and regionType != \"\"'> AND region_type = #{regionType} </if>"
            + "<if test='keyword != null and keyword != \"\"'> AND region_name LIKE CONCAT('%', #{keyword}, '%') </if>"
            + "</script>")
    long count(@Param("regionType") String regionType, @Param("keyword") String keyword);
}
