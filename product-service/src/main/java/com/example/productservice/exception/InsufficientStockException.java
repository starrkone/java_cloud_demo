package com.example.productservice.exception;

/**
 * 库存不足（或商品已下架/已删除导致扣减条件不满足）。
 *
 * 由 ProductService.deduct 抛出，触发事务回滚 —— 这样多商品下单时
 * 只要有一个扣减失败，前面已经扣成功的会自动撤销，不会出现「扣了一半」的中间态。
 */
public class InsufficientStockException extends RuntimeException {

    private final Long productId;
    private final Integer quantity;
    private final Integer available;

    public InsufficientStockException(Long productId, Integer quantity, Integer available) {
        super("商品 " + productId + " 扣减失败：需要 " + quantity + "，当前可扣 " + available);
        this.productId = productId;
        this.quantity = quantity;
        this.available = available;
    }

    public Long getProductId() {
        return productId;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public Integer getAvailable() {
        return available;
    }
}