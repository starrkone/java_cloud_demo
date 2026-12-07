package com.example.searchservice.service;

import com.example.searchservice.client.ProductClient;
import com.example.searchservice.document.ProductDoc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全量同步：把 product-service 的商品全量重建进 ES。
 *
 * 为什么需要它：
 *   ES 是 MySQL 的只读副本，副本随时可能落后或丢失（索引建错、ES 数据卷被清、
 *   CDC 漏了一次）。全量同步就是「一键把副本拉回与权威数据一致」的兜底手段。
 *
 * 采用「先删索引再重建」而不是「逐条覆盖」：
 *   逐条覆盖无法清理「MySQL 里已删除、ES 里还留着」的脏文档；
 *   删索引重建最干净。代价是同步期间检索会短暂降级到 MySQL —— 这正好被降级逻辑接住。
 *
 * 生产上更稳的做法是「写新索引 → 别名切换」（零停机），这里为演示保持简单。
 */
@Service
public class ProductSyncService {

    private static final Logger log = LoggerFactory.getLogger(ProductSyncService.class);
    private static final int PAGE_SIZE = 100;

    private final ElasticsearchOperations operations;
    private final ProductClient productClient;
    private final ProductSearchService productSearchService;

    @Value("${server.port}")
    private int serverPort;

    public ProductSyncService(ElasticsearchOperations operations, ProductClient productClient,
                              ProductSearchService productSearchService) {
        this.operations = operations;
        this.productClient = productClient;
        this.productSearchService = productSearchService;
    }

    public Map<String, Object> fullSync() {
        long start = System.currentTimeMillis();
        Map<String, Object> result = new LinkedHashMap<>();
        IndexOperations indexOps = operations.indexOps(ProductDoc.class);

        try {
            if (indexOps.exists()) {
                indexOps.delete();
                log.info("已删除旧索引 product，开始重建");
            }
            indexOps.createWithMapping();

            long indexed = 0;
            long total = -1;
            int page = 1;
            while (true) {
                Map<String, Object> resp = productClient.page(page, PAGE_SIZE, null, null);
                if (resp == null || Boolean.TRUE.equals(resp.get("degraded"))) {
                    throw new IllegalStateException("商品服务不可用，无法全量同步");
                }
                if (total < 0 && resp.get("total") != null) {
                    total = Long.parseLong(String.valueOf(resp.get("total")));
                }

                List<ProductDoc> docs = new ArrayList<>();
                Object rawItems = resp.get("items");
                if (rawItems instanceof List<?> list) {
                    for (Object o : list) {
                        if (o instanceof Map<?, ?> m) {
                            docs.add(productSearchService.toDoc(castMap(m)));
                        }
                    }
                }
                if (docs.isEmpty()) {
                    break;
                }

                operations.save(docs);
                indexed += docs.size();
                log.info("全量同步第 {} 页，本页 {} 条，累计 {}/{}", page, docs.size(), indexed, total);

                if (docs.size() < PAGE_SIZE || (total >= 0 && indexed >= total)) {
                    break;
                }
                page++;
            }

            // 全量写入后显式刷新，保证同步接口一返回，检索就能看到全部数据
            indexOps.refresh();

            result.put("success", true);
            result.put("indexed", indexed);
            result.put("total", total < 0 ? indexed : total);
            result.put("index", "product");
            log.info("全量同步完成 索引 {} 条，耗时 {} ms", indexed, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.error("全量同步失败", e);
            result.put("success", false);
            result.put("reason", e.toString());
        }

        result.put("costMs", System.currentTimeMillis() - start);
        result.put("servedBy", "search-service:" + serverPort);
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }
}