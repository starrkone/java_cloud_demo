package com.example.orderservice.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * UserClient 的兜底实现。
 *
 * 当 Sentinel 熔断器打开（user-service 变慢或大量报错）时，
 * Feign 不再发真实请求，而是调用这里返回降级数据，避免请求堆积、响应变慢。
 */
@Component
public class UserClientFallback implements UserClient {

    private static final Logger log = LoggerFactory.getLogger(UserClientFallback.class);

    @Override
    public Map<String, Object> getById(Long id) {
        log.warn("user-service 调用失败，触发降级兜底 id={}", id);
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("id", id);
        fallback.put("name", "未知用户(降级)");
        fallback.put("level", "unknown");
        fallback.put("servedBy", "fallback");
        fallback.put("degraded", true);
        return fallback;
    }
}