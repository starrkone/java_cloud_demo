-- 商品域初始化脚本。
-- 商品数据归 product-service 所有，单独一个 cloud_product 库，不与 user/order 混库。
-- 本脚本既服务于「全新数据卷」的自动初始化，也可手动导入到已存在的数据卷：
--   docker exec -i mysql mysql -uroot -proot123 < sql/init/03-product.sql
SET NAMES utf8mb4;
CREATE DATABASE IF NOT EXISTS `cloud_product` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `cloud_product`;
CREATE TABLE IF NOT EXISTS `t_product` (
   `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '商品ID',
   `product_no` VARCHAR(32) NOT NULL COMMENT '商品编码',
   `name` VARCHAR(128) NOT NULL COMMENT '商品名称',
   `subtitle` VARCHAR(256) NOT NULL DEFAULT '' COMMENT '副标题/卖点',
   `category_id` BIGINT NOT NULL DEFAULT 0 COMMENT '类目ID',
   `category_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '类目名（冗余字段，检索时可直接聚合）',
   `brand` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '品牌',
   `price` DECIMAL(12, 2) NOT NULL DEFAULT 0.00 COMMENT '售价',
   `stock` INT NOT NULL DEFAULT 0 COMMENT '库存',
   `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1上架 0下架',
   `deleted` TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除 0未删 1已删',
   `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
   `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
   PRIMARY KEY (`id`),
   UNIQUE KEY `uk_product_no` (`product_no`),
   KEY `idx_category` (`category_id`),
   KEY `idx_name` (`name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '商品表';
USE `cloud_order`;
CREATE TABLE IF NOT EXISTS `t_order_item` (
   `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '明细主键',
   `order_id` BIGINT NOT NULL COMMENT '订单主键',
   `product_id` BIGINT NOT NULL COMMENT '商品ID（逻辑外键，跨服务不建物理约束）',
   `product_name` VARCHAR(128) NOT NULL COMMENT '下单时的商品名快照',
   `unit_price` DECIMAL(12, 2) NOT NULL COMMENT '下单时的单价快照',
   `quantity` INT NOT NULL COMMENT '购买数量',
   `amount` DECIMAL(12, 2) NOT NULL COMMENT 'unit_price * quantity',
   PRIMARY KEY (`id`),
   KEY `idx_order` (`order_id`),
   KEY `idx_product` (`product_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '订单明细表';
-- 种子商品：覆盖 数码 / 家电 / 服饰 三个类目，便于后续 ES 检索演示
USE `cloud_product`;
INSERT INTO `t_product` (
      `id`,
      `product_no`,
      `name`,
      `subtitle`,
      `category_id`,
      `category_name`,
      `brand`,
      `price`,
      `stock`,
      `status`
   )
VALUES (
      1,
      'P20260001',
      '小米14',
      '骁龙8Gen3 徕卡光学镜头',
      1001,
      '数码',
      '小米',
      3999.00,
      100,
      1
   ),
   (
      2,
      'P20260002',
      '小米14 Pro',
      '2K 屏幕 120W 快充',
      1001,
      '数码',
      '小米',
      4999.00,
      50,
      1
   ),
   (
      3,
      'P20260003',
      'Redmi K70',
      '骁龙8Gen2 2K 直屏',
      1001,
      '数码',
      'Redmi',
      2499.00,
      200,
      1
   ),
   (
      4,
      'P20260004',
      '华为 Mate 60 Pro',
      '卫星通话 昆仑玻璃',
      1001,
      '数码',
      '华为',
      6999.00,
      30,
      1
   ),
   (
      5,
      'P20260005',
      '华为 FreeBuds Pro 3',
      '主动降噪 星闪连接',
      1001,
      '数码',
      '华为',
      1499.00,
      80,
      1
   ),
   (
      6,
      'P20260006',
      'iPhone 15',
      'A16 芯片 灵动岛',
      1001,
      '数码',
      'Apple',
      5999.00,
      60,
      1
   ),
   (
      7,
      'P20260007',
      'MacBook Air M3',
      '13 英寸 轻薄本',
      1001,
      '数码',
      'Apple',
      8999.00,
      20,
      1
   ),
   (
      8,
      'P20260008',
      '小米电视 S Pro 65',
      'Mini LED 144Hz',
      1002,
      '家电',
      '小米',
      4999.00,
      15,
      1
   ),
   (
      9,
      'P20260009',
      '美的变频空调 1.5匹',
      '一级能效 静音',
      1002,
      '家电',
      '美的',
      2799.00,
      40,
      1
   ),
   (
      10,
      'P20260010',
      '海尔滚筒洗衣机 10kg',
      '直驱变频 除菌',
      1002,
      '家电',
      '海尔',
      2399.00,
      25,
      1
   ),
   (
      11,
      'P20260011',
      '优衣库摇粒绒外套',
      '保暖 轻便 多色',
      1003,
      '服饰',
      '优衣库',
      199.00,
      300,
      1
   ),
   (
      12,
      'P20260012',
      '耐克 Air Zoom 跑鞋',
      '缓震回弹 透气',
      1003,
      '服饰',
      '耐克',
      899.00,
      120,
      1
   ) ON DUPLICATE KEY
UPDATE `name` =
VALUES(`name`);