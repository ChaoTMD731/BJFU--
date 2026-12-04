package com.bjfu.lincao.platform.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;
import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.platform.dto.ManagedAccount;

public interface ManagedAccountMapper {
    String COLUMNS = "SELECT CAST(account_id AS CHAR), account_name, org_name, COALESCE(role_codes,''), is_active FROM v_platform_account_directory ";
    @DataScope(column="org_id")
    @Select(COLUMNS + "ORDER BY account_id LIMIT #{size} OFFSET #{offset}")
    List<ManagedAccount> list(@Param("size") int size, @Param("offset") long offset);
    @DataScope(column="org_id")
    @Select("SELECT COUNT(*) FROM v_platform_account_directory")
    long count();
    @DataScope(column="org_id")
    @Select(COLUMNS + "WHERE account_id=#{id}")
    ManagedAccount find(long id);
    @DataScope(column="platform_account.org_id")
    @Update("UPDATE platform_account SET is_active=#{active}, session_version=session_version+1 "
          + "WHERE account_id=#{id} AND is_active != #{active} AND NOT EXISTS "
          + "(SELECT 1 FROM platform_account_role ar JOIN platform_role r ON ar.role_id=r.role_id "
          + "WHERE ar.account_id=#{id} AND r.role_code='SYS_ADMIN')")
    int setActive(@Param("id") long id, @Param("active") boolean active);
    @Select("SELECT session_version FROM platform_account WHERE account_id=#{id} AND is_active=1")
    Long activeVersion(long id);

    @org.apache.ibatis.annotations.Select("SELECT person_id FROM platform_account WHERE account_id = #{accountId}")
    Long findPersonId(@org.apache.ibatis.annotations.Param("accountId") long accountId);
}
