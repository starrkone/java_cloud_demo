package com.example.productservice.service;

import com.example.productservice.dto.DeductItem;
import com.example.productservice.dto.DeductResult;
import com.example.productservice.entity.Product;
import com.example.productservice.exception.InsufficientStockException;
import com.example.productservice.mapper.ProductMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 商品领域服务：批量查询、扣减库存、回补库存。
 *
 * 库存扣减的并发正确性完全依赖 ProductMapper.deductStock 里的条件 UPDATE：
 *   UPDATE ... SET stock = stock - ? WHERE id = ? AND stock >= ?
 * 这条 SQL 在 MySQL 行锁保护下是原子的，affected = 0 就说明「库存不够或商品不可售」，
 * 不需要先 SELECT 再 UPDATE（那样中间有窗口，并发下会超卖）。
 */
@Service
public class ProductService {

    private static final Logger log = LoggerFactory.getLogger(ProductService.class);

    private final ProductMapper productMapper;

    public ProductService(ProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    public Product getById(Long id) {
        return productMapper.selectById(id);
    }

    public List<Product> batchGet(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return productMapper.selectBatchIds(ids);
    }

    /**
     * 批量扣减库存，整体要么全成功、要么全回滚。
     *
     * 任一商品扣减失败（库存不足 / 已下架 / 已删除）就抛异常，
     * 由 @Transactional 把本次事务里已经扣成功的商品一并回滚 ——
     * 这比「手动逐个回补」更可靠，因为回补本身也可能失败。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<DeductResult> deduct(List<DeductItem> items) {
        List<DeductResult> results = new ArrayList<>();
        for (DeductItem item : items) {
            int affected = productMapper.deductStock(item.productId(), item.quantity());
            if (affected == 0) {
                Product current = productMapper.selectById(item.productId());
                int available = current == null ? 0 : current.getStock();
                log.warn("库存扣减失败 productId={} 需要={} 可扣={}", item.productId(), item.quantity(), available);
                throw new InsufficientStockException(item.productId(), item.quantity(), available);
            }
            Product after = productMapper.selectById(item.productId());
            int stockAfter = after == null ? 0 : after.getStock();
            results.add(new DeductResult(item.productId(), item.quantity(), stockAfter));
            log.info("库存扣减成功 productId={} quantity={} 剩余库存={}", item.productId(), item.quantity(), stockAfter);
        }
        return results;
    }

    /**
     * 回补库存：下单落库失败时的补偿动作。
     * 注意补偿不是 100% 可靠（这次 HTTP 调用本身也可能失败），生产上要配合定时对账兜底。
     */
    @Transactional(rollbackFor = Exception.class)
    public void restore(List<DeductItem> items) {
        for (DeductItem item : items) {
            productMapper.restoreStock(item.productId(), item.quantity());
            log.warn("库存回补 productId={} quantity={}", item.productId(), item.quantity());
        }
    }
}