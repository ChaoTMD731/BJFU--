-- 从库初始化：指向主库并启动复制（仅在首次建卷时执行）
-- 若 init 失败（主库尚未就绪），可手工执行：
--   docker exec -it lincao-mysql-replica mysql -uroot -plincao_root < ops/docker/replica-init.sql

CHANGE REPLICATION SOURCE TO
  SOURCE_HOST        = 'mysql-master',
  SOURCE_PORT        = 3306,
  SOURCE_USER        = 'repl',
  SOURCE_PASSWORD    = 'repl_pwd',
  SOURCE_AUTO_POSITION = 1,
  GET_SOURCE_PUBLIC_KEY = 1;

START REPLICA;
