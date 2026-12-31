package com.zjgsu.hyh.controller;

import com.zjgsu.hyh.service.OrderService;
import com.zjgsu.hyh.service.OrderService.OrderView;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    /**1. 读取请求中的商品 ID。
     * 2. 获取网关传来的用户身份。
     * 3. 调用 OrderService.createOrder()，创建成功后返回 HTTP 201。
     * 下一步跳转到 orderService.createOrder()。 */
    @PostMapping
    public ResponseEntity<OrderView> createOrder(@RequestBody CreateOrderRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        OrderView order = orderService.createOrder(request.itemId(), userId == null ? request.buyerId() : userId);
        return ResponseEntity.created(URI.create("/api/orders/" + order.id())).body(order);
    }

    @GetMapping("/mine/bought")
    public List<OrderView> bought(@RequestHeader("X-User-Id") String userId) {
        return orderService.listOrders(userId, false);
    }

    @GetMapping("/mine/sold")
    public List<OrderView> sold(@RequestHeader("X-User-Id") String userId) {
        return orderService.listOrders(userId, true);
    }

    @GetMapping("/{orderId}")
    public OrderView getOrder(@PathVariable String orderId,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        return orderService.getOrder(orderId, userId);
    }

    @PostMapping("/{orderId}/{action:pay|ship|receive|cancel}")
    public OrderView transition(@PathVariable String orderId, @PathVariable String action,
            @RequestHeader("X-User-Id") String userId) {
        return orderService.transition(orderId, userId, action);
    }

    public record CreateOrderRequest(String itemId, String buyerId) {
    }
}
