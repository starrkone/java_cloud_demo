package com.example.orderservice.config;

import feign.RequestInterceptor;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feign 出站透传 traceId。
 *
 * MDC 只是当前进程内的 ThreadLocal，不会自动跟着 HTTP 请求走。
 * 若不做这一步，order-service 生成/收到的 traceId 传到 user-service 时就断了，
 * 两边日志会变成两个毫不相干的 id，链路追踪等于白做。
 */
@Configuration
public class FeignTraceConfig {

    @Bean
    public RequestInterceptor traceIdRequestInterceptor() {
        return template -> {
            String traceId = MDC.get(TraceIdFilter.TRACE_ID);
            if (traceId != null && !traceId.isBlank()) {
                template.header(TraceIdFilter.TRACE_HEADER, traceId);
            }
        };
    }
}