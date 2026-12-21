package com.zjgsu.hyh.controller;

import com.zjgsu.hyh.service.ItemService;
import com.zjgsu.hyh.service.ItemService.ItemView;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/items")
public class ItemController {

    private final ItemService itemService;

    public ItemController(ItemService itemService) {
        this.itemService = itemService;
    }

    @GetMapping
    public List<ItemView> search(@RequestParam(defaultValue = "") String keyword) {
        return itemService.search(keyword);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ItemView publish(@RequestBody PublishRequest request, @RequestHeader("X-User-Id") String sellerId) {
        return itemService.publish(sellerId, request.title(), request.price());
    }

    @PatchMapping("/{itemId}/availability")
    public ItemView availability(@PathVariable String itemId, @RequestParam boolean onSale,
            @RequestHeader("X-User-Id") String sellerId) {
        return itemService.changeAvailability(itemId, sellerId, onSale);
    }

    public record PublishRequest(String title, BigDecimal price) {
    }

    @GetMapping("/{itemId}")
    public ItemView getItem(@PathVariable String itemId) {
        return itemService.getItem(itemId);
    }

    @PostMapping("/{itemId}/reserve")
    public ItemView reserve(@PathVariable String itemId) {
        return itemService.reserve(itemId);
    }

    @PostMapping("/internal/{itemId}/reservations/{orderId}")
    public ItemView reserveForOrder(@PathVariable String itemId, @PathVariable String orderId) {
        return itemService.reserveForOrder(itemId, orderId);
    }

    @PostMapping("/internal/{itemId}/reservations/{orderId}/release")
    public void releaseForOrder(@PathVariable String itemId, @PathVariable String orderId) {
        itemService.releaseForOrder(itemId, orderId);
    }
}
