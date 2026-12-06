package com.example.searchservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Map;

/**
 * 调用 product-service 的客户端。两个用途：
 *   1. 全量同步时按页拉取商品，喂给 Elasticsearch
 *   2. ES 不可用时降级查询，直接回源 MySQL
 *
 * 读侧只调这一个接口：/api/product/page 本身就会过滤 status=1（已下架的不进索引）。
 */
@FeignClient(name = "product-service", fallback = ProductClientFallback.class)
public interface ProductClient {

    @GetMapping("/api/product/page")
    Map<String, Object> page(@RequestParam("page") long page,
                             @RequestParam("size") long size,
                             @RequestParam(value = "category", required = false) String category,
                             @RequestParam(value = "keyword", required = false) String keyword);
}