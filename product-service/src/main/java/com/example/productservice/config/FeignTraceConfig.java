// ============================================================================
// Phase 2「双写」Feign 链路透传配置 —— Phase 3 起停用，整体注释保留作参考。
//
// product-service 目前已无任何出站 Feign 调用（唯一的调用方是双写客户端），
// 因此这里的 traceId 拦截器一并停用。
// ============================================================================

//package com.example.productservice.config;
//
//import feign.RequestInterceptor;
//
//import org.slf4j.MDC;
//import org.springframework.context.annotation.Bean;
//import org.springframework.context.annotation.Configuration;
//
///**
// * Feign 出站透传 traceId。MDC 只在当前进程有效，不手动加请求头，链路到下游就断了。
// */
//@Configuration
//public class FeignTraceConfig {
//
//    @Bean
//    public RequestInterceptor traceIdRequestInterceptor() {
//        return template -> {
//            String traceId = MDC.get(TraceIdFilter.TRACE_ID);
//            if (traceId != null && !traceId.isBlank()) {
//                template.header(TraceIdFilter.TRACE_HEADER, traceId);
//            }
//        };
//    }
//}