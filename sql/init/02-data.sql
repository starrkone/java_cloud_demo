SET NAMES utf8mb4;
USE `cloud_user`;
INSERT INTO `t_user` (`id`, `name`, `level`, `age`)
VALUES (1, '用户1', '普通', 20),
   (2, '用户2', 'VIP', 20),
   (3, '用户3', '普通', 20),
   (4, '用户4', 'VIP', 20),
   (5, '用户5', '普通', 20),
   (6, '用户6', 'VIP', 20),
   (7, '用户7', '普通', 20),
   (8, '用户8', 'VIP', 20),
   (9, '用户9', '普通', 20),
   (10, '用户10', 'VIP', 20) ON DUPLICATE KEY
UPDATE `name` =
VALUES(`name`);
USE `cloud_order`;
INSERT INTO `t_order` (`order_no`, `user_id`, `amount`, `status`)
VALUES ('ORD2026000001', 1, 99.00, 1),
   ('ORD2026000002', 2, 199.00, 0) ON DUPLICATE KEY
UPDATE `amount` =
VALUES(`amount`);