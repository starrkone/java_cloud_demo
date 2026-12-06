package com.example.productservice.config;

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
 * traceId 注入过滤器 —— 与 user-service / order-service 实现完全一致。
 *
 *  1. 从请求头 X-Trace-Id 取 traceId（上游传下来的），没有就自己生成
 *  2. 放进 MDC，日志 pattern 里的 %X{traceId} 就能打出来
 *  3. 只有「自己生成」的 traceId 才回写响应头，避免经网关时响应头重复
 *  4. finally 里必须 remove —— Tomcat 线程会复用，不清会把上一个请求的 traceId 串过来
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