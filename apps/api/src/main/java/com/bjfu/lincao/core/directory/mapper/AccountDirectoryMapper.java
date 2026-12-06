package com.bjfu.lincao.core.directory.mapper;

import java.util.List;

import com.bjfu.lincao.common.datascope.DataScope;
import com.bjfu.lincao.core.directory.dto.AccountDirectoryOptions.Organization;
import com.bjfu.lincao.core.directory.dto.AccountDirectoryOptions.Person;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface AccountDirectoryMapper {
    @DataScope(column = "org_id")
    @Select("SELECT CAST(org_id AS CHAR), org_name FROM core_org WHERE is_active=1 ORDER BY org_path")
    List<Organization> organizations();

    @DataScope(column = "p.org_id")
    @Select("SELECT CAST(p.person_id AS CHAR), p.person_name, CAST(p.org_id AS CHAR) "
            + "FROM core_person p JOIN core_org o ON o.org_id=p.org_id "
            + "WHERE p.employ_status='ACTIVE' AND o.is_active=1 ORDER BY p.person_name, p.person_id")
    List<Person> people();

    @DataScope(column = "org_id")
    @Select("SELECT COUNT(*) FROM core_org WHERE org_id=#{orgId} AND is_active=1")
    int organizationAvailable(long orgId);

    @DataScope(column = "org_id")
    @Select("SELECT COUNT(*) FROM core_person WHERE person_id=#{personId} AND org_id=#{orgId} AND employ_status='ACTIVE'")
    int personAvailable(@Param("personId") long personId, @Param("orgId") long orgId);
}
