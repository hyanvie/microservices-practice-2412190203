package com.zjgsu.hyh.gateway.security;

import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** 商品查询的单网关固定窗口限流。 */
@Component
public class ItemRateLimitFilter implements GlobalFilter, Ordered {
    private static final long WINDOW_NANOS = TimeUnit.SECONDS.toNanos(1);
    private final int limit;
    private long windowStarted = System.nanoTime();
    private int accepted;

    public ItemRateLimitFilter(@Value("${gateway.item-rate-limit:10}") int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("商品查询限流阈值必须大于 0");
        }
        this.limit = limit;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (HttpMethod.GET.equals(exchange.getRequest().getMethod()) && (path.equals("/api/items") || path.startsWith("/api/items/"))
                && !tryAcquire()) {
            exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            exchange.getResponse().getHeaders().set("Retry-After", "1");
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    private synchronized boolean tryAcquire() {
        long now = System.nanoTime();
        if (now - windowStarted >= WINDOW_NANOS) {
            windowStarted = now;
            accepted = 0;
        }
        if (accepted >= limit) {
            return false;
        }
        accepted++;
        return true;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
