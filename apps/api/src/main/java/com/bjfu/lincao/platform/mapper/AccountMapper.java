package com.bjfu.lincao.platform.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 账号仓储。platform_* 属于数据范围白名单（登录本身不能受组织过滤）。
 */
public interface AccountMapper {

    @Select("SELECT account_id, account_name, password_hash, person_id, org_id, fail_count, "
            + "locked_until, is_active, session_version FROM platform_account WHERE account_name = #{accountName} AND deleted_at IS NULL")
    AccountRow findByAccountName(@Param("accountName") String accountName);

    @Select("SELECT account_id, account_name, password_hash, person_id, org_id, fail_count, "
            + "locked_until, is_active, session_version FROM platform_account WHERE account_id = #{accountId}")
    AccountRow findById(@Param("accountId") long accountId);

    @Select("SELECT r.role_code FROM platform_account_role ar "
            + "JOIN platform_role r ON r.role_id = ar.role_id "
            + "WHERE ar.account_id = #{accountId} ORDER BY r.role_id")
    List<String> findRoleCodes(@Param("accountId") long accountId);

    @Select("SELECT p.person_name FROM core_person p WHERE p.person_id = #{personId}")
    String findPersonName(@Param("personId") long personId);

    @Select("SELECT o.org_name, o.org_path FROM core_org o WHERE o.org_id = #{orgId}")
    OrgRow findOrg(@Param("orgId") long orgId);

    @Update("UPDATE platform_account SET last_login_at = UTC_TIMESTAMP(), fail_count = 0, "
            + "locked_until = NULL WHERE account_id = #{accountId}")
    int markLoginSuccess(@Param("accountId") long accountId);

    @Update("UPDATE platform_account SET fail_count = fail_count + 1, "
            + "locked_until = CASE WHEN fail_count + 1 >= #{maxFail} "
            + "THEN DATE_ADD(UTC_TIMESTAMP(), INTERVAL #{lockMinutes} MINUTE) ELSE locked_until END "
            + "WHERE account_id = #{accountId}")
    int markLoginFailure(@Param("accountId") long accountId,
                         @Param("maxFail") int maxFail,
                         @Param("lockMinutes") int lockMinutes);

    /** 数据库行→DTO 用，不在接口上暴露 password_hash 之外的敏感信息。 */
    class AccountRow {
        private Long accountId;
        private String accountName;
        private String passwordHash;
        private Long personId;
        private Long orgId;
        private Integer failCount;
        private java.time.LocalDateTime lockedUntil;
        private Boolean isActive;
        private long sessionVersion;
        public long getSessionVersion() { return sessionVersion; }
        public void setSessionVersion(long value) { sessionVersion = value; }

        public Long getAccountId() { return accountId; }
        public void setAccountId(Long accountId) { this.accountId = accountId; }
        public String getAccountName() { return accountName; }
        public void setAccountName(String accountName) { this.accountName = accountName; }
        public String getPasswordHash() { return passwordHash; }
        public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
        public Long getPersonId() { return personId; }
        public void setPersonId(Long personId) { this.personId = personId; }
        public Long getOrgId() { return orgId; }
        public void setOrgId(Long orgId) { this.orgId = orgId; }
        public Integer getFailCount() { return failCount; }
        public void setFailCount(Integer failCount) { this.failCount = failCount; }
        public java.time.LocalDateTime getLockedUntil() { return lockedUntil; }
        public void setLockedUntil(java.time.LocalDateTime lockedUntil) { this.lockedUntil = lockedUntil; }
        public Boolean getIsActive() { return isActive; }
        public void setIsActive(Boolean isActive) { this.isActive = isActive; }
    }

    class OrgRow {
        private String orgName;
        private String orgPath;

        public String getOrgName() { return orgName; }
        public void setOrgName(String orgName) { this.orgName = orgName; }
        public String getOrgPath() { return orgPath; }
        public void setOrgPath(String orgPath) { this.orgPath = orgPath; }
    }
}
