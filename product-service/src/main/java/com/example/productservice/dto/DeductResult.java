package com.example.productservice.dto;

/**
 * 单项扣减结果：扣完之后剩余多少库存，方便调用方和日志直接观察。
 */
public record DeductResult(Long productId, Integer quantity, Integer stockAfter) {
}