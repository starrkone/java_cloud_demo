package com.example.productservice.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.productservice.dto.DeductItem;
import com.example.productservice.dto.DeductResult;
import com.example.productservice.entity.Product;
import com.example.productservice.exception.InsufficientStockException;
import com.example.productservice.mapper.ProductMapper;
import com.example.productservice.service.ProductService;
// Phase 2 双写已停用（索引改由 CDC 维护），保留 import 作参考：
// import com.example.productservice.service.SearchSyncService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 商品服务对外接口。
 *
 * 分两类：
 *   1. 面向用户的商品维护（CRUD + 分页查询）
 *   2. 面向 order-service 的内部接口（批量取价 / 扣库存 / 回补库存）
 *
 * 返回值里的 servedBy 每次请求现算，绝不缓存 —— 多副本时能看出是哪台机器响应的。
 */
@RestController
@RequestMapping("/api/product")
@Tag(name = "商品接口", description = "商品维护与库存操作。下单取价、扣库存都以这里的 MySQL 数据为准")
public class ProductController {

    private static final Logger log = LoggerFactory.getLogger(ProductController.class);

    private final ProductMapper productMapper;
    private final ProductService productService;
    // Phase 2 双写已停用（索引改由 CDC 维护）：
    // private final SearchSyncService searchSyncService;

    @Value("${server.port}")
    private int serverPort;

    public ProductController(ProductMapper productMapper, ProductService productService) {
        this.productMapper = productMapper;
        this.productService = productService;
        // this.searchSyncService = searchSyncService;
    }

    @Operation(summary = "查询商品", description = "按 ID 查询商品详情，返回价格与库存的实时值")
    @GetMapping("/{id}")
    public Map<String, Object> getById(
            @Parameter(description = "商品 ID", example = "1") @PathVariable("id") Long id) {
        Product product = productService.getById(id);
        Map<String, Object> result = new LinkedHashMap<>();
        if (product == null) {
            result.put("id", id);
            result.put("error", "商品不存在");
            result.put("servedBy", servedBy());
            result.put("time", LocalTime.now().withNano(0).toString());
            return result;
        }
        result.putAll(toView(product));
        result.put("servedBy", servedBy());
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }

    @Operation(summary = "分页查询商品",
            description = "按类目/关键词过滤，按 ID 倒序分页。后续 search-service 的 ES 不可用时，"
                    + "会用这个接口做降级兜底")
    @GetMapping("/page")
    public Map<String, Object> page(
            @Parameter(description = "页码，从 1 开始", example = "1") @RequestParam(defaultValue = "1") long page,
            @Parameter(description = "每页条数", example = "10") @RequestParam(defaultValue = "10") long size,
            @Parameter(description = "类目名，如 数码") @RequestParam(required = false) String category,
            @Parameter(description = "商品名关键词（模糊匹配）") @RequestParam(required = false) String keyword) {
        QueryWrapper<Product> wrapper = new QueryWrapper<>();
        wrapper.eq("status", 1);
        if (category != null && !category.isBlank()) {
            wrapper.eq("category_name", category);
        }
        if (keyword != null && !keyword.isBlank()) {
            wrapper.like("name", keyword);
        }
        wrapper.orderByDesc("id");

        Page<Product> result = productMapper.selectPage(new Page<>(page, size), wrapper);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", result.getTotal());
        body.put("page", result.getCurrent());
        body.put("size", result.getSize());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Product p : result.getRecords()) {
            items.add(toView(p));
        }
        body.put("items", items);
        body.put("servedBy", servedBy());
        return body;
    }

    @Operation(summary = "新增商品",
            description = "商品编码 productNo 必须唯一。事务提交后由 CDC（binlog → Kafka）异步同步到检索索引")
    @PostMapping
    public Map<String, Object> create(@RequestBody Product body) {
        productMapper.insert(body);
        log.info("新增商品 id={} name={} price={} stock={}",
                body.getId(), body.getName(), body.getPrice(), body.getStock());
        // Phase 2 双写已停用：变更由 CDC（binlog → Debezium → Kafka）异步同步到索引
        // searchSyncService.index(body);
        Map<String, Object> result = new LinkedHashMap<>(toView(body));
        result.put("created", true);
        result.put("servedBy", servedBy());
        return result;
    }

    @Operation(summary = "更新商品",
            description = "只更新传入的字段，未传的保持原值。变更提交后由 CDC 异步同步到检索索引")
    @PutMapping("/{id}")
    public Map<String, Object> update(
            @Parameter(description = "商品 ID", example = "1") @PathVariable("id") Long id,
            @RequestBody Product body) {
        Product product = productMapper.selectById(id);
        Map<String, Object> result = new LinkedHashMap<>();
        if (product == null) {
            result.put("id", id);
            result.put("error", "商品不存在，更新失败");
            result.put("servedBy", servedBy());
            return result;
        }

        if (body.getName() != null) {
            product.setName(body.getName());
        }
        if (body.getSubtitle() != null) {
            product.setSubtitle(body.getSubtitle());
        }
        if (body.getCategoryId() != null) {
            product.setCategoryId(body.getCategoryId());
        }
        if (body.getCategoryName() != null) {
            product.setCategoryName(body.getCategoryName());
        }
        if (body.getBrand() != null) {
            product.setBrand(body.getBrand());
        }
        if (body.getPrice() != null) {
            product.setPrice(body.getPrice());
        }
        if (body.getStock() != null) {
            product.setStock(body.getStock());
        }
        if (body.getStatus() != null) {
            product.setStatus(body.getStatus());
        }
        productMapper.updateById(product);

        log.info("更新商品 id={} name={} price={} stock={} status={}",
                product.getId(), product.getName(), product.getPrice(), product.getStock(), product.getStatus());
        // Phase 2 双写已停用：变更由 CDC 异步同步到索引
        // searchSyncService.index(product);
        result.putAll(toView(product));
        result.put("updated", true);
        result.put("servedBy", servedBy());
        return result;
    }

    @Operation(summary = "删除商品",
            description = "逻辑删除：deleted 置 1。删除事件同样由 CDC 捕获，检索侧据此下线该商品")
    @DeleteMapping("/{id}")
    public Map<String, Object> delete(
            @Parameter(description = "商品 ID", example = "1") @PathVariable("id") Long id) {
        int affected = productMapper.deleteById(id);
        log.info("删除商品 id={} affected={}", id, affected);
        // Phase 2 双写已停用：逻辑删除也是一条 UPDATE，同样会被 CDC 捕获
        // if (affected > 0) {
        //     searchSyncService.delete(id);
        // }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("deleted", affected > 0);
        result.put("servedBy", servedBy());
        return result;
    }

    /**
     * 内部接口：批量取商品，供 order-service 下单时取名称/价格/库存。
     * 请求体：{ "ids": [1, 2] }
     */
    @Operation(summary = "批量查询商品（内部）",
            description = "供 order-service 下单时批量取价。返回的列表可能少于请求的 ID 数，"
                    + "说明有商品不存在或已被逻辑删除，调用方必须自行校验")
    @PostMapping("/batch")
    public Map<String, Object> batch(@RequestBody Map<String, Object> body) {
        List<Long> ids = new ArrayList<>();
        Object raw = body.get("ids");
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o != null) {
                    ids.add(Long.valueOf(String.valueOf(o)));
                }
            }
        }
        List<Product> products = productService.batchGet(ids);
        log.info("批量查询商品 请求数={} 命中数={}", ids.size(), products.size());

        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Product p : products) {
            items.add(toView(p));
        }
        result.put("products", items);
        result.put("count", items.size());
        result.put("servedBy", servedBy());
        return result;
    }

    /**
     * 内部接口：扣减库存。
     * 请求体：{ "items": [ { "productId": 1, "quantity": 2 } ] }
     * 全部成功返回 success=true；任一失败则整体回滚并返回 success=false + 失败原因。
     */
    @Operation(summary = "扣减库存（内部）",
            description = "条件扣减 + 事务保证：多商品要么全扣成功、要么全回滚，不会扣一半")
    @PostMapping("/deduct")
    public Map<String, Object> deduct(@RequestBody Map<String, Object> body) {
        List<DeductItem> items = parseItems(body);

        Map<String, Object> result = new LinkedHashMap<>();
        try {
            List<DeductResult> deducted = productService.deduct(items);
            result.put("success", true);
            List<Map<String, Object>> list = new ArrayList<>();
            for (DeductResult d : deducted) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("productId", d.productId());
                m.put("quantity", d.quantity());
                m.put("stockAfter", d.stockAfter());
                list.add(m);
            }
            result.put("items", list);
        } catch (InsufficientStockException e) {
            // 事务已回滚，前面扣成功的商品也一并撤销了
            result.put("success", false);
            result.put("reason", "库存不足或商品不可售");
            result.put("productId", e.getProductId());
            result.put("quantity", e.getQuantity());
            result.put("available", e.getAvailable());
        }
        result.put("servedBy", servedBy());
        return result;
    }

    /**
     * 内部接口：回补库存。下单落库失败时的补偿动作。
     * 请求体与 deduct 相同。
     */
    @Operation(summary = "回补库存（内部）", description = "下单落库失败时的补偿动作，参数与扣减相同")
    @PostMapping("/restore")
    public Map<String, Object> restore(@RequestBody Map<String, Object> body) {
        List<DeductItem> items = parseItems(body);
        productService.restore(items);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("restored", items.size());
        result.put("servedBy", servedBy());
        return result;
    }

    private List<DeductItem> parseItems(Map<String, Object> body) {
        List<DeductItem> items = new ArrayList<>();
        Object raw = body.get("items");
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    Object pid = m.get("productId");
                    Object qty = m.get("quantity");
                    if (pid != null && qty != null) {
                        items.add(new DeductItem(
                                Long.valueOf(String.valueOf(pid)),
                                Integer.valueOf(String.valueOf(qty))));
                    }
                }
            }
        }
        return items;
    }

    private Map<String, Object> toView(Product p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("productNo", p.getProductNo());
        m.put("name", p.getName());
        m.put("subtitle", p.getSubtitle());
        m.put("categoryId", p.getCategoryId());
        m.put("categoryName", p.getCategoryName());
        m.put("brand", p.getBrand());
        m.put("price", p.getPrice());
        m.put("stock", p.getStock());
        m.put("status", p.getStatus());
        return m;
    }

    private String servedBy() {
        return "product-service:" + serverPort;
    }
}