package com.example.orderservice.controller;

import com.example.orderservice.client.UserClient;
import com.example.orderservice.entity.Order;
import com.example.orderservice.mapper.OrderMapper;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/order")
@Tag(name = "订单接口", description = "下单接口。用户信息经 OpenFeign 调 user-service 获取，不做跨库关联")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final UserClient userClient;
    private final DiscoveryClient discoveryClient;
    private final OrderMapper orderMapper;

    @Value("${server.port}")
    private int serverPort;

    public OrderController(UserClient userClient, DiscoveryClient discoveryClient, OrderMapper orderMapper) {
        this.userClient = userClient;
        this.discoveryClient = discoveryClient;
        this.orderMapper = orderMapper;
    }

    /**
     * 下单接口：自己并不认识 user-service 的 IP，全靠 Feign + Nacos 找到并调用。
     * 用户信息必须走远程调用拿，本地库里只有 user_id 这个逻辑外键。
     * 访问：http://localhost:8081/api/order/1
     */
    @Operation(summary = "下单",
            description = "先通过 Feign 校验用户是否存在，通过后落库到 cloud_order.t_order 并回查真实值。"
                    + "用户不存在或 user-service 已熔断降级时拒绝下单，返回 200 且带 error 字段，不产生脏订单。")
    @GetMapping("/{userId}")
    public Map<String, Object> create(
            @Parameter(description = "用户 ID", example = "1") @PathVariable("userId") Long userId) {
        log.info("收到下单请求 userId={}", userId);

        // 这一行看起来是本地方法调用，实际是一次跨服务的 HTTP 请求
        Map<String, Object> user = userClient.getById(userId);

        Map<String, Object> order = new LinkedHashMap<>();

        // 用户不存在、或 user-service 已熔断降级时，都不允许盲写订单
        if (user == null || user.get("error") != null || Boolean.TRUE.equals(user.get("degraded"))) {
            boolean degraded = user != null && Boolean.TRUE.equals(user.get("degraded"));
            log.warn("拒绝下单 userId={} 原因={}", userId, degraded ? "user-service 已降级" : "用户不存在");
            order.put("error", degraded
                    ? "用户服务不可用（已降级），暂不创建订单"
                    : "用户不存在，拒绝下单");
            order.put("userId", userId);
            order.put("threadName", Thread.currentThread().getName());
            order.put("servedBy", "order-service:" + serverPort);
            order.put("time", LocalTime.now().withNano(0).toString());
            return order;
        }

        // 用户校验通过，落库到自己的 cloud_order.t_order
        Order entity = new Order();
        entity.setOrderNo("ORD" + System.currentTimeMillis());
        entity.setUserId(userId);
        entity.setAmount(new BigDecimal("99.00"));
        entity.setStatus(0);
        orderMapper.insert(entity);

        // 回查一次，让返回的金额/状态/创建时间都是数据库里的真实值，而不是内存里的臆测
        Order saved = orderMapper.selectById(entity.getId());

        order.put("orderId", entity.getOrderNo());
        order.put("id", entity.getId());
        order.put("user", user);
        order.put("amount", saved != null ? saved.getAmount() : entity.getAmount());
        order.put("status", saved != null ? saved.getStatus() : entity.getStatus());
        order.put("createdAt", saved != null ? saved.getCreatedAt().toString() : LocalTime.now().withNano(0).toString());
        order.put("threadName", Thread.currentThread().getName());

        order.put("servedBy", "order-service:" + serverPort);
        log.info("下单成功 userId={} orderId={} amount={}", userId, entity.getOrderNo(),
                saved != null ? saved.getAmount() : entity.getAmount());
        return order;
    }

    /**
     * 观察点1：Feign 客户端 Bean 到底是什么类 —— 一个动态生成的代理类。
     * 访问：http://localhost:8081/api/order/proxy-info
     */
    @Hidden // 诊断接口，暴露代理实现类名，不纳入对外文档
    @GetMapping("/proxy-info")
    public Map<String, Object> proxyInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("beanClass", userClient.getClass().getName());
        info.put("isProxy", java.lang.reflect.Proxy.isProxyClass(userClient.getClass()));
        info.put("interfaces", List.of(userClient.getClass().getInterfaces()).toString());
        info.put("invocationHandler", java.lang.reflect.Proxy.getInvocationHandler(userClient).getClass().getName());
        return info;
    }

    /**
     * 观察点2：从注册中心看 user-service 有几个实例、地址是什么。
     * 访问：http://localhost:8081/api/order/instances
     */
    @Hidden // 诊断接口，暴露内网实例地址，不纳入对外文档
    @GetMapping("/instances")
    public List<Map<String, Object>> instances() {
        List<ServiceInstance> list = discoveryClient.getInstances("user-service");
        List<Map<String, Object>> result = new ArrayList<>();
        for (ServiceInstance i : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("serviceId", i.getServiceId());
            m.put("host", i.getHost());
            m.put("port", i.getPort());
            m.put("uri", i.getUri().toString());
            m.put("metadata", i.getMetadata());
            result.add(m);
        }
        return result;
    }
}