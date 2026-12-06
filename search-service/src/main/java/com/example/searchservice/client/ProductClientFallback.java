package com.example.searchservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ProductClient 的兜底实现。
 *
 * 商品服务不可用 + ES 也不可用时，检索确实无源可取，只能返回空结果并明确标记 degraded，
 * 让调用方/前端知道「这不是没有商品，而是后端降级了」。
 */
@Component
public class ProductClientFallback implements ProductClient {

    private static final Logger log = LoggerFactory.getLogger(ProductClientFallback.class);

    @Override
    public Map<String, Object> page(long page, long size, String category, String keyword) {
        log.warn("product-service 分页查询失败，触发降级兜底 page={} size={}", page, size);
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("total", 0);
        fallback.put("page", page);
        fallback.put("size", size);
        fallback.put("items", List.of());
        fallback.put("degraded", true);
        fallback.put("reason", "商品服务不可用");
        return fallback;
    }
}