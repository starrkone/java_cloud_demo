package com.example.orderservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

/**
 * 远程调用 user-service 的客户端。
 *
 * 关键：这里【没有实现类】。
 * Spring 启动时为这个接口生成动态代理对象（JDK Proxy），
 * 代理里做的事：查 Nacos 拿到 user-service 的实例列表 → 选一台 → 发 HTTP 请求 → 反序列化返回。
 */
@FeignClient(name = "user-service", fallback = UserClientFallback.class)     // 写服务名，不写 IP 和端口
public interface UserClient {

    @GetMapping("/api/user/{id}")
    Map<String, Object> getById(@PathVariable("id") Long id);
}