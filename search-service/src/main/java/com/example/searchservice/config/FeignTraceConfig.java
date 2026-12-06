package com.example.searchservice.config;

import feign.RequestInterceptor;

import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Feign 出站透传 traceId：MDC 只在当前进程有效，不手动加请求头，链路到下游就断了。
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