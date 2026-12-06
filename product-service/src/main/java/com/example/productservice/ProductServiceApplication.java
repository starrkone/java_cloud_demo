package com.example.productservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
// Phase 2 双写已停用（索引改由 CDC 维护），product-service 不再有出站 Feign 调用：
// import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 商品服务（product-service）。
 *
 * 定位是商品域的「写侧 + 权威数据源」：
 *   - 商品的增删改、取价、扣减库存都走这里，落 MySQL
 *   - 变更通过 CDC 异步同步到检索索引（MySQL binlog → Debezium → Kafka → search-service），
 *     业务代码不参与索引维护，事务提交即产生事件
 *   - 交易链路（下单）必须读这里，不能读 ES —— ES 是最终一致，可能拿到旧价
 */
@SpringBootApplication
@EnableDiscoveryClient
// @EnableFeignClients  // Phase 2 双写已停用
public class ProductServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProductServiceApplication.class, args);
    }
}