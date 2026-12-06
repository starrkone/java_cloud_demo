package com.example.orderservice.dto;

import java.util.List;

/**
 * 下单请求体：
 * {
 *   "userId": 1,
 *   "items": [ { "productId": 1, "quantity": 2 }, { "productId": 3, "quantity": 1 } ]
 * }
 *
 * 下单必须指定具体商品和数量 —— 金额不再硬编码，而是由 product-service 的实时价格算出来。
 */
public record CreateOrderRequest(Long userId, List<Item> items) {

    public record Item(Long productId, Integer quantity) {
    }
}