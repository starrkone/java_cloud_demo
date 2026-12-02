-- 初始化脚本由 mysql 客户端以 latin1 连接执行，必须先声明连接字符集，
-- 否则脚本里的中文（库名注释、DEFAULT '普通' 等）会被按 latin1 解释而乱码
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `cloud_user` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS `cloud_order` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `cloud_user`;
CREATE TABLE IF NOT EXISTS `t_user` (
   `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
   `name` VARCHAR(64) NOT NULL COMMENT '用户昵称',
   `level` VARCHAR(16) NOT NULL DEFAULT '普通' COMMENT '会员等级：普通/VIP',
   `age` INT NOT NULL DEFAULT 0 COMMENT '年龄',
   `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1正常 0禁用',
   `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 0未删 1已删',
   `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
   `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
   PRIMARY KEY (`id`),
   KEY `idx_name` (`name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户表';
USE `cloud_order`;
CREATE TABLE IF NOT EXISTS `t_order` (
   `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单主键',
   `order_no` VARCHAR(32) NOT NULL COMMENT '业务单号 ORD...',
   `user_id` BIGINT NOT NULL COMMENT '下单用户ID（逻辑外键）',
   `amount` DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '订单金额',
   `status` TINYINT NOT NULL DEFAULT 0 COMMENT '0待支付 1已支付 2已取消',
   `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 0未删 1已删',
   `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
   `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
   PRIMARY KEY (`id`),
   UNIQUE KEY `uk_order_no` (`order_no`),
   KEY `idx_user_created` (`user_id`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '订单表';