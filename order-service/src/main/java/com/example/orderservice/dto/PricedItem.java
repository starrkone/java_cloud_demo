package com.example.orderservice.dto;

import java.math.BigDecimal;

/**
 * 校验并定价后的单项商品。
 * 单价取自 product-service 的 MySQL 实时值，一经确认就作为快照写入 t_order_item。
 */
public record PricedItem(Long productId, String productName, BigDecimal unitPrice,
                         Integer quantity, BigDecimal amount) {
}