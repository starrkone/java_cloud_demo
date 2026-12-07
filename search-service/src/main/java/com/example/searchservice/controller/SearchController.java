package com.example.searchservice.controller;

import com.example.searchservice.service.ProductSearchService;
import com.example.searchservice.service.ProductSyncService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 检索服务对外接口。
 *
 * 两类：
 *   1. 面向用户：GET /api/search —— 关键词 + 类目 + 排序 + 分页，走 ES
 *   2. 面向运维：POST /sync 全量重建索引 —— 索引错乱/丢失时的兜底修复
 *
 * 索引数据由 CDC 驱动（MySQL binlog → Debezium → Kafka → ProductCdcListener）。
 *
 * 所有查询返回体都带 source（elasticsearch / mysql / none）与 degraded，
 * 一眼就能看出这次结果是走了 ES 还是降级回了 MySQL。
 */
@RestController
@RequestMapping("/api/search")
@Tag(name = "检索接口", description = "商品检索读侧。ES 不可用时自动降级回 MySQL，返回体标明 source/degraded")
public class SearchController {

    private final ProductSearchService productSearchService;
    private final ProductSyncService productSyncService;

    public SearchController(ProductSearchService productSearchService, ProductSyncService productSyncService) {
        this.productSearchService = productSearchService;
        this.productSyncService = productSyncService;
    }

    @Operation(summary = "商品检索",
            description = "关键词走 multi_match（名称 3 倍权重、副标题 2 倍、品牌 1 倍，operator=AND）；"
                    + "category 精确过滤；sort 支持 price_asc / price_desc / stock_desc / id_desc，"
                    + "不传则按相关性排序。ES 异常时降级查 MySQL 并返回 degraded=true")
    @GetMapping
    public Map<String, Object> search(
            @Parameter(description = "关键词，如 小米") @RequestParam(required = false) String keyword,
            @Parameter(description = "类目名，如 数码") @RequestParam(required = false) String category,
            @Parameter(description = "页码，从 1 开始", example = "1") @RequestParam(defaultValue = "1") long page,
            @Parameter(description = "每页条数，最大 100", example = "10") @RequestParam(defaultValue = "10") long size,
            @Parameter(description = "排序：price_asc / price_desc / stock_desc / id_desc")
            @RequestParam(required = false) String sort) {
        return productSearchService.search(keyword, category, page, size, sort);
    }

    @Operation(summary = "全量重建索引（运维）",
            description = "删除 product 索引后从 product-service 全量拉取商品重建。"
                    + "用于 CDC 漏事件、索引 mapping 变更、或 ES 数据丢失后的兜底修复")
    @PostMapping("/sync")
    public Map<String, Object> sync() {
        return productSyncService.fullSync();
    }

    @Operation(summary = "索引状态", description = "查看 ES 是否可用以及索引里的文档数，验证同步结果用")
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return productSearchService.stats();
    }
}