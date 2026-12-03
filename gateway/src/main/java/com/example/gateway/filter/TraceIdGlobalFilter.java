package com.example.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * 链路起点：网关是所有外部流量的入口，traceId 在这里生成并往下游透传。
 *
 * 做的事：
 *  1. 有 X-Trace-Id 就用，没有就生成一个
 *  2. 塞进转发给下游的请求头，order-service / user-service 的过滤器会接着往下传
 *  3. 回写响应头，调用方拿它来查日志
 *  4. 记一条访问日志：方法、路径、状态码、耗时
 *
 * 注意 WebFlux 的坑：MDC 基于 ThreadLocal，而 Reactor 一个请求可能跨多个线程执行，
 * 在链路开头 put 进去、在结尾读出来，大概率已经换了线程、MDC 里是空的。
 * 所以这里的做法是「在真正打日志的那一刻才 put」，打完立刻 remove，
 * 保证日志行带得上 traceId，也不会泄漏到 Netty 复用的线程上。
 */
@Component
public class TraceIdGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(TraceIdGlobalFilter.class);

    public static final String TRACE_ID = "traceId";
    public static final String TRACE_HEADER = "X-Trace-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String traceId = exchange.getRequest().getHeaders().getFirst(TRACE_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        String finalTraceId = traceId;

        String method = exchange.getRequest().getMethod().name();
        String path = exchange.getRequest().getURI().getPath();
        long start = System.currentTimeMillis();

        // 响应头回写 traceId，方便调用方拿着它来查日志
        exchange.getResponse().getHeaders().set(TRACE_HEADER, finalTraceId);

        // 改写请求头，让下游服务能接到同一个 traceId
        ServerWebExchange mutated = exchange.mutate()
                .request(r -> r.headers(h -> h.set(TRACE_HEADER, finalTraceId)))
                .build();

        return chain.filter(mutated).doFinally(signal -> {
            long cost = System.currentTimeMillis() - start;
            HttpStatusCode status = mutated.getResponse().getStatusCode();
            MDC.put(TRACE_ID, finalTraceId);
            try {
                log.info("{} {} -> {} 耗时 {}ms", method, path, status == null ? "-" : status.value(), cost);
            } finally {
                MDC.remove(TRACE_ID);
            }
        });
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}