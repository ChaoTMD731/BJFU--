-- Report content requires a visible report and at least one assigned template role.
CREATE OR REPLACE VIEW v_rpt_template_reader AS
SELECT DISTINCT g.template_id, ar.account_id
FROM rpt_template_grant g JOIN platform_role ro ON ro.role_code=g.role_code
JOIN platform_account_role ar ON ar.role_id=ro.role_id;
