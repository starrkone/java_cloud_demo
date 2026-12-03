package com.example.orderservice.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * traceId 注入过滤器 —— 自研轻量链路追踪，零第三方依赖。
 *
 * 为什么不用 Sleuth：Spring Cloud 2023（配 Spring Boot 3.2）已经彻底移除 Sleuth，
 * 网上教程里那些 spring-cloud-starter-sleuth 依赖在这套版本上会直接启动失败。
 *
 * 做的事：
 *  1. 从请求头 X-Trace-Id 取 traceId（网关传下来的），没有就自己生成一个
 *  2. 放进 MDC，日志 pattern 里的 %X{traceId} 就能打出来
 *  3. 只有「自己生成」的 traceId 才回写响应头 —— 经网关进来的请求，
 *     响应头由网关统一写，这里再写一遍会让客户端收到两个同名的 X-Trace-Id
 *  4. finally 里必须 remove —— Tomcat 线程会复用，不清会把上一个请求的 traceId
 *     串到下一个请求上，这是自研方案最容易翻车的地方
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    public static final String TRACE_ID = "traceId";
    public static final String TRACE_HEADER = "X-Trace-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String traceId = request.getHeader(TRACE_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = newTraceId();
            // 直连本服务时自己就是链路起点，回写出去方便调用方查日志
            response.setHeader(TRACE_HEADER, traceId);
        }

        MDC.put(TRACE_ID, traceId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(TRACE_ID);
        }
    }

    public static String newTraceId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}