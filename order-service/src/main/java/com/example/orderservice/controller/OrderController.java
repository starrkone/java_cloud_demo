package com.example.orderservice.controller;

import com.example.orderservice.client.UserClient;
import com.example.orderservice.dto.CreateOrderRequest;
import com.example.orderservice.service.OrderService;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单服务对外接口。
 *
 * 下单要跨两个服务：user-service 校验用户、product-service 取价扣库存。
 * 本服务只保存 user_id / product_id 这类逻辑外键，不做跨库关联查询。
 */
@RestController
@RequestMapping("/api/order")
@Tag(name = "订单接口", description = "下单接口。用户信息调 user-service，商品价格与库存调 product-service")
public class OrderController {

    /** 兼容旧 GET 接口时使用的默认商品与数量 */
    private static final Long DEFAULT_PRODUCT_ID = 1L;
    private static final Integer DEFAULT_QUANTITY = 1;

    private final UserClient userClient;
    private final DiscoveryClient discoveryClient;
    private final OrderService orderService;

    public OrderController(UserClient userClient, DiscoveryClient discoveryClient, OrderService orderService) {
        this.userClient = userClient;
        this.discoveryClient = discoveryClient;
        this.orderService = orderService;
    }

    /**
     * 下单：必须指定具体商品和数量，金额由 product-service 的实时价格算出来。
     * 请求体：{"userId":1,"items":[{"productId":1,"quantity":2},{"productId":3,"quantity":1}]}
     */
    @Operation(summary = "下单（多商品）",
            description = "先经 Feign 校验用户，再批量取商品实时价格与库存，校验通过后扣减库存，"
                    + "最后在本地事务里写入 t_order 与 t_order_item（明细中保存商品名与单价快照）。"
                    + "任一环节失败都不产生脏订单；落库失败会自动回补库存。")
    @PostMapping
    public Map<String, Object> create(@RequestBody CreateOrderRequest request) {
        return orderService.create(request);
    }

    /**
     * 兼容旧版下单入口：路径里只有 userId，内部自动补一个默认商品（1 件）。
     * 保留它是为了让 README 里的验证命令和 deploy.sh 的 curl 不失效。
     */
    @Operation(summary = "下单（兼容旧版）",
            description = "等价于用默认商品（productId=1、数量 1）下单。保留此接口是为了兼容既有调用方")
    @GetMapping("/{userId}")
    public Map<String, Object> createLegacy(
            @Parameter(description = "用户 ID", example = "1") @PathVariable("userId") Long userId) {
        CreateOrderRequest request = new CreateOrderRequest(
                userId, List.of(new CreateOrderRequest.Item(DEFAULT_PRODUCT_ID, DEFAULT_QUANTITY)));
        return orderService.create(request);
    }

    /**
     * 观察点1：Feign 客户端 Bean 到底是什么类 —— 一个动态生成的代理类。
     * 访问：http://localhost:8081/api/order/proxy-info
     */
    @Hidden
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
    @Hidden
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