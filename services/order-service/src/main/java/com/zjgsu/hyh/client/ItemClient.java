package com.zjgsu.hyh.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

@FeignClient(name = "item-service", path = "/api/items")
public interface ItemClient {

    @GetMapping("/{itemId}")
    ItemView getItem(@PathVariable("itemId") String itemId);

    @PostMapping("/internal/{itemId}/reservations/{orderId}")
    ItemView reserve(@PathVariable("itemId") String itemId, @PathVariable("orderId") String orderId);

    @PostMapping("/internal/{itemId}/reservations/{orderId}/release")
    void release(@PathVariable("itemId") String itemId, @PathVariable("orderId") String orderId);
}
