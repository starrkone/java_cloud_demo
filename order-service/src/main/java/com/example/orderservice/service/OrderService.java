package com.example.orderservice.service;

import com.example.orderservice.client.ProductClient;
import com.example.orderservice.client.UserClient;
import com.example.orderservice.dto.CreateOrderRequest;
import com.example.orderservice.dto.PricedItem;
import com.example.orderservice.entity.Order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 下单编排：跨服务调用 + 校验 + 扣库存 + 落库 + 失败补偿。
 *
 * 执行顺序刻意如此：
 *   1. 校验用户（Feign user-service）
 *   2. 批量取商品实时价格与库存（Feign product-service）
 *   3. 本地校验：存在 / 已上架 / 库存够
 *   4. 扣库存（Feign product-service，内部是事务化条件扣减）
 *   5. 落库（本地事务，t_order + t_order_item）
 *   6. 落库失败 → 调 restore 回补库存
 *
 * 远程调用全部发生在事务之外，只有第 5 步进本地事务，避免数据库连接被网络等待占住。
 * 不引入 Seata：这个链路用「条件扣减（天然防超卖）+ 失败补偿」就够了，
 * 但要清楚补偿本身也可能失败，生产环境必须配合定时对账兜底。
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final UserClient userClient;
    private final ProductClient productClient;
    private final OrderPersistService orderPersistService;

    @Value("${server.port}")
    private int serverPort;

    public OrderService(UserClient userClient, ProductClient productClient,
                        OrderPersistService orderPersistService) {
        this.userClient = userClient;
        this.productClient = productClient;
        this.orderPersistService = orderPersistService;
    }

    public Map<String, Object> create(CreateOrderRequest request) {
        if (request == null || request.userId() == null) {
            return fail("缺少 userId");
        }
        Long userId = request.userId();
        List<CreateOrderRequest.Item> items = request.items();
        if (items == null || items.isEmpty()) {
            return fail("下单必须指定商品");
        }
        for (CreateOrderRequest.Item item : items) {
            if (item == null || item.productId() == null || item.quantity() == null) {
                return fail("商品明细缺少 productId 或 quantity");
            }
            if (item.quantity() <= 0) {
                return fail("购买数量必须大于 0，productId=" + item.productId());
            }
        }

        log.info("收到下单请求 userId={} 明细数={}", userId, items.size());

        // 1. 校验用户：用户不存在或 user-service 已熔断降级时，不允许盲写订单
        Map<String, Object> user = userClient.getById(userId);
        if (user == null || user.get("error") != null || Boolean.TRUE.equals(user.get("degraded"))) {
            boolean degraded = user != null && Boolean.TRUE.equals(user.get("degraded"));
            log.warn("拒绝下单 userId={} 原因={}", userId, degraded ? "user-service 已降级" : "用户不存在");
            return fail(degraded ? "用户服务不可用（已降级），暂不创建订单" : "用户不存在，拒绝下单");
        }

        // 2. 批量取商品实时价格与库存
        List<Long> productIds = new ArrayList<>();
        for (CreateOrderRequest.Item item : items) {
            productIds.add(item.productId());
        }
        Map<String, Object> batchBody = new LinkedHashMap<>();
        batchBody.put("ids", productIds);
        Map<String, Object> batch = productClient.batch(batchBody);
        if (batch == null || Boolean.TRUE.equals(batch.get("degraded"))) {
            log.warn("拒绝下单 userId={} 原因=商品服务不可用", userId);
            return fail("商品服务不可用（已降级），暂不创建订单");
        }

        Map<Long, Map<String, Object>> productMap = new LinkedHashMap<>();
        Object rawProducts = batch.get("products");
        if (rawProducts instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> m && m.get("id") != null) {
                    productMap.put(Long.valueOf(String.valueOf(m.get("id"))), castMap(m));
                }
            }
        }

        // 3. 本地校验 + 定价
        List<PricedItem> priced = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (CreateOrderRequest.Item item : items) {
            Map<String, Object> p = productMap.get(item.productId());
            if (p == null) {
                log.warn("拒绝下单 userId={} 原因=商品不存在 productId={}", userId, item.productId());
                return fail("商品不存在或已下架，productId=" + item.productId());
            }
            Object status = p.get("status");
            if (status == null || Integer.parseInt(String.valueOf(status)) != 1) {
                log.warn("拒绝下单 userId={} 原因=商品已下架 productId={}", userId, item.productId());
                return fail("商品已下架，productId=" + item.productId());
            }
            int stock = Integer.parseInt(String.valueOf(p.get("stock")));
            if (stock < item.quantity()) {
                log.warn("拒绝下单 userId={} 原因=库存不足 productId={} 需要={} 可售={}",
                        userId, item.productId(), item.quantity(), stock);
                return fail("库存不足，productId=" + item.productId()
                        + " 需要 " + item.quantity() + " 件，当前仅 " + stock + " 件");
            }

            BigDecimal unitPrice = toBigDecimal(p.get("price"));
            BigDecimal amount = unitPrice.multiply(BigDecimal.valueOf(item.quantity()));
            total = total.add(amount);
            priced.add(new PricedItem(item.productId(), String.valueOf(p.get("name")),
                    unitPrice, item.quantity(), amount));
        }
        log.info("商品校验通过 productIds={} 合计金额={}", productIds, total);

        // 4. 扣库存：product-service 内部是事务化条件扣减，多商品要么全扣要么全回滚
        List<Map<String, Object>> deductItems = new ArrayList<>();
        for (PricedItem item : priced) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("productId", item.productId());
            m.put("quantity", item.quantity());
            deductItems.add(m);
        }
        Map<String, Object> deductBody = new LinkedHashMap<>();
        deductBody.put("items", deductItems);
        Map<String, Object> deduct = productClient.deduct(deductBody);
        if (deduct == null || !Boolean.TRUE.equals(deduct.get("success"))) {
            Object reason = deduct == null ? null : deduct.get("reason");
            log.warn("扣减库存失败 userId={} 原因={}", userId, reason);
            return fail("库存扣减失败：" + (reason == null ? "商品服务异常" : reason));
        }
        log.info("库存扣减成功 userId={} 明细数={}", userId, priced.size());

        // 5. 落库（本地事务）。失败则回补库存
        try {
            Order saved = orderPersistService.save(userId, priced, total);
            return success(saved, user, priced, total);
        } catch (Exception e) {
            log.error("订单落库失败，开始回补库存 userId={}", userId, e);
            Map<String, Object> restoreBody = new LinkedHashMap<>();
            restoreBody.put("items", deductItems);
            productClient.restore(restoreBody);
            return fail("订单落库失败，库存已回补");
        }
    }

    private Map<String, Object> success(Order saved, Map<String, Object> user,
                                        List<PricedItem> priced, BigDecimal total) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", saved.getOrderNo());
        result.put("id", saved.getId());
        result.put("user", user);

        List<Map<String, Object>> itemViews = new ArrayList<>();
        for (PricedItem item : priced) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("productId", item.productId());
            m.put("productName", item.productName());
            m.put("unitPrice", item.unitPrice());
            m.put("quantity", item.quantity());
            m.put("amount", item.amount());
            itemViews.add(m);
        }
        result.put("items", itemViews);
        result.put("amount", saved != null ? saved.getAmount() : total);
        result.put("status", saved != null ? saved.getStatus() : 0);
        result.put("createdAt", saved != null && saved.getCreatedAt() != null
                ? saved.getCreatedAt().toString() : LocalTime.now().withNano(0).toString());
        result.put("threadName", Thread.currentThread().getName());
        result.put("servedBy", "order-service:" + serverPort);
        result.put("time", LocalTime.now().withNano(0).toString());

        log.info("下单成功 userId={} orderId={} 明细数={} 总额={}",
                user.get("id"), saved == null ? null : saved.getOrderNo(), priced.size(), total);
        return result;
    }

    private Map<String, Object> fail(String reason) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("error", reason);
        result.put("threadName", Thread.currentThread().getName());
        result.put("servedBy", "order-service:" + serverPort);
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return new BigDecimal(String.valueOf(value));
    }
}