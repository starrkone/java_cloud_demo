-- CDC 专用账号。
-- Debezium 伪装成 MySQL 从库读取 binlog，需要的权限与业务账号完全不同：
--   REPLICATION SLAVE  —— 建立 binlog dump 连接（核心权限）
--   REPLICATION CLIENT —— 查 binlog 位点 / SHOW MASTER STATUS
--   SELECT             —— 全量快照阶段读取表数据
--   RELOAD             —— 刷新表元数据（DDL 变更后重新读表结构）
--   SHOW DATABASES     —— 读取库列表
-- 注意：本脚本只在「全新数据卷」首次初始化时自动执行；
-- 已有数据卷需要手动导入：docker exec -i mysql mysql -uroot -proot123 < sql/init/04-cdc.sql
CREATE USER IF NOT EXISTS 'debezium' @'%' IDENTIFIED WITH caching_sha2_password BY 'dbz123456';
GRANT SELECT,
   RELOAD,
   SHOW DATABASES,
   REPLICATION SLAVE,
   REPLICATION CLIENT ON *.* TO 'debezium' @'%';
FLUSH PRIVILEGES;