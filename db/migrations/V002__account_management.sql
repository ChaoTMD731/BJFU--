-- Existing sessions start at version zero. Deactivation revokes that version.
SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
  AND table_name='platform_account' AND column_name='session_version'), 'DO 0',
  'ALTER TABLE platform_account ADD session_version BIGINT NOT NULL DEFAULT 0');
PREPARE ddl FROM @ddl;
EXECUTE ddl;
DEALLOCATE PREPARE ddl;

CREATE OR REPLACE VIEW v_platform_account_directory AS
SELECT a.account_id, a.account_name, a.org_id, o.org_name, a.is_active,
       GROUP_CONCAT(r.role_code ORDER BY r.role_code) AS role_codes
FROM platform_account a JOIN core_org o ON o.org_id=a.org_id
LEFT JOIN platform_account_role ar ON ar.account_id=a.account_id
LEFT JOIN platform_role r ON r.role_id=ar.role_id
GROUP BY a.account_id,a.account_name,a.org_id,o.org_name,a.is_active;
