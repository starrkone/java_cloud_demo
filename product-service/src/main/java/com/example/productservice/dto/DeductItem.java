package com.example.productservice.dto;

/**
 * 扣减 / 回补库存的单项参数。
 * 与 order-service 的请求体结构保持一致：{ "productId": 101, "quantity": 2 }
 */
public record DeductItem(Long productId, Integer quantity) {
}