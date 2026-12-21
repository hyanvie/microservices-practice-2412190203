package com.zjgsu.hyh.review;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "order-service", path = "/api/orders")
public interface OrderClient {
    @GetMapping("/{id}")
    OrderView getOrder(@PathVariable("id") String id, @RequestHeader("X-User-Id") String userId);

    record OrderView(String id, String buyerId, String sellerId, String status) {
    }
}
