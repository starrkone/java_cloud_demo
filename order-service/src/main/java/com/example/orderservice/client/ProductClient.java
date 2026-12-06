package com.example.orderservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * 远程调用 product-service 的客户端。
 *
 * 下单链路对商品只有三件事：批量取价、扣库存、失败回补。
 * 全部走 POST 是因为参数是列表，GET 拼 query 既难看又容易超长。
 *
 * 注意：这里读的是 MySQL 的实时价格，绝不能改成读 Elasticsearch ——
 * ES 是最终一致的只读副本，改价后可能几秒内还是旧值，拿它算订单金额会资损。
 */
@FeignClient(name = "product-service", fallback = ProductClientFallback.class)
public interface ProductClient {

    @PostMapping("/api/product/batch")
    Map<String, Object> batch(@RequestBody Map<String, Object> body);

    @PostMapping("/api/product/deduct")
    Map<String, Object> deduct(@RequestBody Map<String, Object> body);

    @PostMapping("/api/product/restore")
    Map<String, Object> restore(@RequestBody Map<String, Object> body);
}