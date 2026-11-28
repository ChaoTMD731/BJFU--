-- 主库初始化：创建复制账号（仅在首次建卷时执行）
-- 说明：MySQL 8 默认 caching_sha2_password，从库非 SSL 连接需 GET_SOURCE_PUBLIC_KEY=1
CREATE USER IF NOT EXISTS 'repl'@'%' IDENTIFIED WITH caching_sha2_password BY 'repl_pwd';
GRANT REPLICATION SLAVE ON *.* TO 'repl'@'%';
FLUSH PRIVILEGES;

-- 便于排查：打印 GTID 与 binlog 状态
SHOW MASTER STATUS;
