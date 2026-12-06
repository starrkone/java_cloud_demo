package com.example.orderservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ProductClient 的兜底实现。
 *
 * 商品服务不可用时，价格和库存都拿不到 —— 此时绝不能「猜一个价格」继续下单，
 * 只能拒绝。所以兜底返回 degraded=true，由 OrderService 判定后直接拒单。
 */
@Component
public class ProductClientFallback implements ProductClient {

    private static final Logger log = LoggerFactory.getLogger(ProductClientFallback.class);

    @Override
    public Map<String, Object> batch(Map<String, Object> body) {
        log.warn("product-service 批量取价失败，触发降级兜底");
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("products", List.of());
        fallback.put("degraded", true);
        fallback.put("reason", "商品服务不可用");
        return fallback;
    }

    @Override
    public Map<String, Object> deduct(Map<String, Object> body) {
        log.warn("product-service 扣减库存失败，触发降级兜底");
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("success", false);
        fallback.put("degraded", true);
        fallback.put("reason", "商品服务不可用，无法扣减库存");
        return fallback;
    }

    @Override
    public Map<String, Object> restore(Map<String, Object> body) {
        log.error("product-service 回补库存失败，库存可能已少扣，需要人工对账");
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("success", false);
        fallback.put("degraded", true);
        return fallback;
    }
}