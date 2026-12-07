package com.example.searchservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 商品检索服务（search-service）。
 *
 * CQRS 的「读侧」：
 *   - 只读 Elasticsearch，不连 MySQL，不承担任何写职责
 *   - 数据来源：CDC（MySQL binlog → Debezium → Kafka）实时喂入，POST /api/search/sync 可全量重建
 *   - ES 不可用时降级：Feign 回查 product-service 的分页接口，保证检索不整体挂掉
 *
 * 为什么读写要分开：
 *   检索要的是「多条件模糊匹配 + 排序 + 高亮」，这是倒排索引的强项、MySQL LIKE 的灾难；
 *   交易要的是「强一致 + 事务」，这是 MySQL 的强项。一套存储同时满足两者必然有一头将就。
 */
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
public class SearchServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(SearchServiceApplication.class, args);
    }
}