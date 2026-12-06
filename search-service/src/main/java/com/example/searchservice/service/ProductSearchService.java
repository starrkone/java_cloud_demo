package com.example.searchservice.service;

import co.elastic.clients.elasticsearch._types.SortOptions;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.example.searchservice.client.ProductClient;
import com.example.searchservice.document.ProductDoc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.stereotype.Service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 检索的核心逻辑：ES 查询 + 索引维护 + 降级回源。
 *
 * 这里体现了 CQRS 读侧的三个关键决策：
 *   1. 查询走 ES（倒排索引），不是 MySQL LIKE
 *   2. ES 报错（连不上 / 索引不存在 / 查询失败）一律降级回 MySQL 分页，
 *      保证「检索挂了不影响用户逛商品」，返回体用 source/degraded 明示当前数据源
 *   3. 索引维护（建索引、单文档写、删文档）只由本服务做，写侧永远不直接碰 ES
 */
@Service
public class ProductSearchService {

    private static final Logger log = LoggerFactory.getLogger(ProductSearchService.class);

    /** 关键词命中的字段及权重：名称最重要，其次副标题，最后品牌 */
    private static final String[] KEYWORD_FIELDS = {"name^3", "subtitle^2", "brand"};
    private static final long MAX_PAGE_SIZE = 100;

    private final ElasticsearchOperations operations;
    private final ProductClient productClient;

    @Value("${server.port}")
    private int serverPort;

    public ProductSearchService(ElasticsearchOperations operations, ProductClient productClient) {
        this.operations = operations;
        this.productClient = productClient;
    }

    public Map<String, Object> search(String keyword, String category, long page, long size, String sort) {
        long start = System.currentTimeMillis();
        long current = page < 1 ? 1 : page;
        long pageSize = size < 1 ? 10 : Math.min(size, MAX_PAGE_SIZE);

        try {
            NativeQuery query = buildQuery(keyword, category, current, pageSize, sort);
            SearchHits<ProductDoc> hits = operations.search(query, ProductDoc.class);

            List<Map<String, Object>> items = new ArrayList<>();
            for (SearchHit<ProductDoc> hit : hits.getSearchHits()) {
                Map<String, Object> item = toView(hit.getContent());
                item.put("score", hit.getScore());
                items.add(item);
            }

            Map<String, Object> result = baseResult(current, pageSize);
            result.put("total", hits.getTotalHits());
            result.put("items", items);
            result.put("source", "elasticsearch");
            result.put("degraded", false);
            result.put("costMs", System.currentTimeMillis() - start);
            log.info("ES 检索 keyword={} category={} 命中={}", keyword, category, hits.getTotalHits());
            return result;
        } catch (Exception e) {
            // ES 连不上、索引不存在、查询语法问题，统统降级。检索是「可以降级」的功能，
            // 交易（下单）才必须强一致，两者的容错策略不该一样
            log.warn("ES 检索失败，降级回源 MySQL：{}", e.toString());
            return fallbackToMysql(keyword, category, current, pageSize, e, start);
        }
    }

    // ===== Phase 2 双写接收端 —— Phase 3 起停用，保留注释作参考 =====
    // 索引写入现在只由 indexFromCdc / deleteFromCdc（CDC 消费）与 ProductSyncService.fullSync（兜底）驱动。
    //
    // /** 单文档写入：双写时调这里 */
    // public Map<String, Object> index(Map<String, Object> body) {
    //     ensureIndex();
    //     ProductDoc doc = toDoc(body);
    //     operations.save(doc);
    //     refreshIndex();
    //
    //     Map<String, Object> result = new LinkedHashMap<>();
    //     result.put("indexed", true);
    //     result.put("id", doc.getId());
    //     result.put("index", "product");
    //     result.put("servedBy", servedBy());
    //     log.info("索引写入成功 id={} name={}", doc.getId(), doc.getName());
    //     return result;
    // }

    /**
     * CDC 写入：Debezium 捕获到的 MySQL 行变更，直接落索引。
     *
     * 和 index() 的区别是「不强制 refresh」：
     *   index() 服务于同步调用（写完马上要能搜到），CDC 是异步链路，
     *   延迟本来就由 Kafka 消费位点决定，再多一次刷盘只会拖慢吞吐。
     * 入参是数据库行（snake_case 列名），不是 product-service 的商品视图。
     */
    public void indexFromCdc(Map<String, Object> row) {
        ensureIndex();
        ProductDoc doc = toDocFromRow(row);
        if (doc.getId() == null) {
            log.warn("CDC 事件缺少主键 id，跳过 row={}", row);
            return;
        }
        operations.save(doc);
        log.info("CDC 索引写入 id={} name={} status={}", doc.getId(), doc.getName(), doc.getStatus());
    }

    /** CDC 删除：binlog 里的 DELETE 事件 */
    public void deleteFromCdc(Long id) {
        try {
            ensureIndex();
            operations.delete(String.valueOf(id), ProductDoc.class);
            log.info("CDC 索引删除 id={}", id);
        } catch (Exception e) {
            // 文档本来就不在也算删除成功，CDC 重放时不该因为「删了两次」报错
            log.warn("CDC 索引删除失败（视为已删除）id={} 原因={}", id, e.toString());
        }
    }

    /**
     * 把 Debezium 吐出的数据库行转成索引文档。
     *
     * 数据库列是 snake_case（product_no / category_id），索引文档是 camelCase，
     * 这里做一次键名归一化，然后复用 toDoc，避免维护两套字段映射。
     */
    public ProductDoc toDocFromRow(Map<String, Object> row) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            normalized.put(toCamel(entry.getKey()), entry.getValue());
        }
        return toDoc(normalized);
    }

    private String toCamel(String column) {
        if (column == null || column.indexOf('_') < 0) {
            return column;
        }
        StringBuilder sb = new StringBuilder(column.length());
        boolean upperNext = false;
        for (char c : column.toCharArray()) {
            if (c == '_') {
                upperNext = true;
                continue;
            }
            sb.append(upperNext ? Character.toUpperCase(c) : c);
            upperNext = false;
        }
        return sb.toString();
    }

    // /** 单文档删除：双写时调这里 */
    // public Map<String, Object> delete(Long id) {
    //     Map<String, Object> result = new LinkedHashMap<>();
    //     try {
    //         ensureIndex();
    //         operations.delete(String.valueOf(id), ProductDoc.class);
    //         refreshIndex();
    //         result.put("deleted", true);
    //         log.info("索引删除成功 id={}", id);
    //     } catch (Exception e) {
    //         // 索引不存在 / 文档本来就不在，对调用方都算「已删除」，不必让双写失败
    //         log.warn("索引删除失败（视为已删除）id={} 原因={}", id, e.toString());
    //         result.put("deleted", true);
    //         result.put("warning", e.getMessage());
    //     }
    //     result.put("id", id);
    //     result.put("servedBy", servedBy());
    //     return result;
    // }

    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("index", "product");
        try {
            ensureIndex();
            long count = operations.count(
                    NativeQuery.builder().withQuery(q -> q.matchAll(m -> m)).build(), ProductDoc.class);
            result.put("docCount", count);
            result.put("esAvailable", true);
        } catch (Exception e) {
            result.put("docCount", -1);
            result.put("esAvailable", false);
            result.put("reason", e.toString());
        }
        result.put("servedBy", servedBy());
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }

    /**
     * 建索引 + 建 mapping（幂等）。mapping 直接来自 ProductDoc 上的 @Field 注解，
     * 不再手写 JSON —— 注解和文档类永远同步，不会出现「代码改了 mapping 忘了改」。
     */
    public void ensureIndex() {
        IndexOperations indexOps = operations.indexOps(ProductDoc.class);
        if (!indexOps.exists()) {
            indexOps.createWithMapping();
            log.info("索引 product 不存在，已按 ProductDoc 的字段注解创建 mapping");
        }
    }

    // /**
    //  * 强制刷新索引，让刚写入的文档立刻可被搜索到（双写路径专用，已随双写停用）。
    //  *
    //  * ES 写入是「先写内存 buffer / translog，默认 1 秒后 refresh 才进 segment 可检索」，
    //  * 双写是同步调用，写完马上要能搜到，所以显式 refresh 换确定性。
    //  * CDC 是异步链路，延迟由消费位点决定，不需要每条都强制刷盘；
    //  * 全量同步在结尾统一刷新一次即可（见 ProductSyncService）。
    //  */
    // private void refreshIndex() {
    //     try {
    //         operations.indexOps(ProductDoc.class).refresh();
    //     } catch (Exception e) {
    //         log.warn("索引刷新失败（不影响数据最终可见）原因={}", e.toString());
    //     }
    // }

    private NativeQuery buildQuery(String keyword, String category, long page, long size, String sort) {
        Query query = Query.of(q -> q.bool(b -> {
            // 已下架的不给搜，这是业务规则，放在 filter 里不参与打分
            b.filter(f -> f.term(t -> t.field("status").value(1)));
            if (category != null && !category.isBlank()) {
                b.filter(f -> f.term(t -> t.field("categoryName").value(category)));
            }
            if (keyword != null && !keyword.isBlank()) {
                // operator=AND：中文被 standard 分词器切成单字后，要求所有字都命中，
                // 否则「小米」会命中所有带「米」字的商品
                b.must(m -> m.multiMatch(mm -> mm
                        .query(keyword)
                        .fields(List.of(KEYWORD_FIELDS))
                        .operator(Operator.And)));
            }
            return b;
        }));

        var builder = NativeQuery.builder()
                .withQuery(query)
                .withPageable(PageRequest.of((int) (page - 1), (int) size))
                .withTrackTotalHits(true); // 不加这句 total 会被截断成 10000

        SortOptions sortBy = resolveSort(sort);
        if (sortBy != null) {
            builder.withSort(sortBy);
        }
        return builder.build();
    }

    /**
     * 排序用 ES 原生的 SortOptions（field + order），而不是 Spring Data 的 Sort：
     * ELC 客户端下排序直接下发到 ES，由 ES 用倒排索引/列存完成，不在 JVM 内存里排。
     */
    private SortOptions resolveSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return null; // 默认按相关性 _score 排序
        }
        String field;
        SortOrder order;
        switch (sort) {
            case "price_asc" -> {
                field = "price";
                order = SortOrder.Asc;
            }
            case "price_desc" -> {
                field = "price";
                order = SortOrder.Desc;
            }
            case "stock_desc" -> {
                field = "stock";
                order = SortOrder.Desc;
            }
            case "id_desc" -> {
                field = "id";
                order = SortOrder.Desc;
            }
            default -> {
                return null;
            }
        }
        return SortOptions.of(s -> s.field(f -> f.field(field).order(order)));
    }

    private Map<String, Object> fallbackToMysql(String keyword, String category, long page, long size,
                                                Exception cause, long start) {
        Map<String, Object> mysqlResp = productClient.page(page, size, category, keyword);

        Map<String, Object> result = baseResult(page, size);
        result.put("source", "mysql");
        result.put("degraded", true);
        result.put("reason", "ES 不可用：" + cause.getMessage());
        result.put("costMs", System.currentTimeMillis() - start);

        if (mysqlResp == null || Boolean.TRUE.equals(mysqlResp.get("degraded"))) {
            result.put("total", 0);
            result.put("items", List.of());
            result.put("source", "none");
            result.put("reason", "ES 与商品服务均不可用");
            result.put("costMs", System.currentTimeMillis() - start);
            return result;
        }

        result.put("total", mysqlResp.get("total"));
        result.put("items", mysqlResp.get("items"));
        result.put("fallbackServedBy", mysqlResp.get("servedBy"));
        log.info("降级查询完成 keyword={} category={} 命中={}", keyword, category, mysqlResp.get("total"));
        return result;
    }

    private Map<String, Object> baseResult(long page, long size) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("page", page);
        result.put("size", size);
        result.put("servedBy", servedBy());
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }

    private Map<String, Object> toView(ProductDoc doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", doc.getId());
        m.put("productNo", doc.getProductNo());
        m.put("name", doc.getName());
        m.put("subtitle", doc.getSubtitle());
        m.put("categoryId", doc.getCategoryId());
        m.put("categoryName", doc.getCategoryName());
        m.put("brand", doc.getBrand());
        m.put("price", doc.getPrice());
        m.put("stock", doc.getStock());
        m.put("status", doc.getStatus());
        return m;
    }

    /** 把 product-service 返回的商品视图转成索引文档（全量同步与双写共用） */
    public ProductDoc toDoc(Map<String, Object> body) {
        ProductDoc doc = new ProductDoc();
        doc.setId(toLong(body.get("id")));
        doc.setProductNo(toStr(body.get("productNo")));
        doc.setName(toStr(body.get("name")));
        doc.setSubtitle(toStr(body.get("subtitle")));
        doc.setCategoryId(toLong(body.get("categoryId")));
        doc.setCategoryName(toStr(body.get("categoryName")));
        doc.setBrand(toStr(body.get("brand")));
        Object price = body.get("price");
        doc.setPrice(price == null ? null : Double.valueOf(String.valueOf(price)));
        doc.setStock(toInt(body.get("stock")));
        doc.setStatus(toInt(body.get("status")));
        return doc;
    }

    private Long toLong(Object v) {
        return v == null ? null : Long.valueOf(String.valueOf(v));
    }

    private Integer toInt(Object v) {
        return v == null ? null : Integer.valueOf(String.valueOf(v));
    }

    private String toStr(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private String servedBy() {
        return "search-service:" + serverPort;
    }
}