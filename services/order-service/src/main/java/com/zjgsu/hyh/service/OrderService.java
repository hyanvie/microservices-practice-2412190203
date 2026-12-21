package com.zjgsu.hyh.service;

import com.zjgsu.hyh.client.ItemClient;
import com.zjgsu.hyh.client.ItemView;
import com.zjgsu.hyh.messaging.OrderCreatedPublisher;
import feign.FeignException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.List;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class OrderService {
    private static final Logger LOG = LoggerFactory.getLogger(OrderService.class);

    private final ItemClient itemClient;
    private final Map<String, OrderView> orders = new ConcurrentHashMap<>();
    private final JdbcTemplate jdbcTemplate;
    private final Optional<OrderCreatedPublisher> publisher;

    public OrderService(ItemClient itemClient) {
        this(itemClient, null);
    }

    public OrderService(ItemClient itemClient, JdbcTemplate jdbcTemplate) {
        this(itemClient, jdbcTemplate, Optional.empty());
    }

    @Autowired
    public OrderService(ItemClient itemClient, JdbcTemplate jdbcTemplate,
            Optional<OrderCreatedPublisher> publisher) {
        this.itemClient = itemClient;
        this.jdbcTemplate = jdbcTemplate;
        this.publisher = publisher;
    }

    public OrderView createOrder(String itemId, String buyerId) {
        if (itemId == null || itemId.isBlank() || buyerId == null || buyerId.isBlank()) {
            throw new InvalidOrderException("itemId 和 buyerId 不能为空");
        }

        ItemView item = fetchItem(itemId);
        if (buyerId.equals(item.sellerId())) {
            throw new InvalidOrderException("Cannot buy your own item");
        }
        if (!item.onSale()) {
            throw new InvalidOrderException("商品当前不可购买：" + itemId);
        }

        OrderView order = new OrderView(
                UUID.randomUUID().toString(),
                item.id(),
                buyerId,
                item.sellerId(),
                item.price(),
                "PENDING_PAYMENT",
                Instant.now());
        try {
            itemClient.reserve(itemId, order.id());
        } catch (FeignException.Conflict exception) {
            throw new InvalidOrderException("商品已被其他订单锁定", exception);
        } catch (FeignException exception) {
            compensateReservation(order, exception);
            throw new DependencyUnavailableException("商品库存锁定失败", exception);
        }
        if (jdbcTemplate != null) {
            try {
                jdbcTemplate.update(
                    "INSERT INTO orders (id, item_id, buyer_id, seller_id, price, status, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    order.id(),
                    order.itemId(),
                    order.buyerId(),
                    order.sellerId(),
                    order.price(),
                    order.status(),
                    order.createdAt());
            } catch (RuntimeException exception) {
                compensateReservation(order, exception);
                throw exception;
            }
            publisher.ifPresent(sender -> sender.publish(order));
        } else {
            orders.put(order.id(), order);
        }
        return order;
    }

    private void compensateReservation(OrderView order, RuntimeException original) {
        try {
            itemClient.release(order.itemId(), order.id());
        } catch (RuntimeException failure) {
            original.addSuppressed(failure);
            LOG.error("库存补偿失败 orderId={}", order.id(), failure);
        }
    }

    public OrderView getOrder(String orderId) {
        if (jdbcTemplate != null) {
            return jdbcTemplate.query(
                    "SELECT id, item_id, buyer_id, seller_id, price, status, created_at "
                            + "FROM orders WHERE id = ?",
                    (resultSet, rowNum) -> new OrderView(
                            resultSet.getString("id"),
                            resultSet.getString("item_id"),
                            resultSet.getString("buyer_id"),
                            resultSet.getString("seller_id"),
                            resultSet.getBigDecimal("price"),
                            resultSet.getString("status"),
                            resultSet.getTimestamp("created_at").toInstant()),
                    orderId).stream().findFirst().orElseThrow(() -> new OrderNotFoundException(orderId));
        }
        OrderView order = orders.get(orderId);
        if (order == null) {
            throw new OrderNotFoundException(orderId);
        }
        return order;
    }

    public List<OrderView> listOrders(String userId, boolean sold) {
        if (userId == null || userId.isBlank()) {
            throw new ForbiddenOrderException();
        }
        if (jdbcTemplate != null) {
            String column = sold ? "seller_id" : "buyer_id";
            return jdbcTemplate.query(
                    "SELECT id, item_id, buyer_id, seller_id, price, status, created_at FROM orders WHERE "
                            + column + " = ? ORDER BY created_at DESC LIMIT 100",
                    (rs, row) -> new OrderView(rs.getString("id"), rs.getString("item_id"),
                            rs.getString("buyer_id"), rs.getString("seller_id"), rs.getBigDecimal("price"),
                            rs.getString("status"), rs.getTimestamp("created_at").toInstant()), userId);
        }
        return orders.values().stream()
                .filter(order -> userId.equals(sold ? order.sellerId() : order.buyerId()))
                .sorted(Comparator.comparing(OrderView::createdAt).reversed()).limit(100).toList();
    }

    /** 订单参与者才能读取订单；网关已经校验并传递身份。 */
    public OrderView getOrder(String orderId, String userId) {
        OrderView order = getOrder(orderId);
        if (userId != null && !userId.equals(order.buyerId()) && !userId.equals(order.sellerId())) {
            throw new ForbiddenOrderException();
        }
        return order;
    }

    /** 使用条件更新避免多个订单实例同时推进同一订单状态。 */
    public OrderView transition(String orderId, String userId, String action) {
        OrderView order = getOrder(orderId);
        String owner = "ship".equals(action) ? order.sellerId() : order.buyerId();
        if (!owner.equals(userId)) {
            throw new ForbiddenOrderException();
        }
        if ("cancel".equals(action) && "CANCELLED".equals(order.status())) {
            releaseReservation(order);
            return order;
        }
        String expected;
        String next;
        switch (action) {
            case "pay" -> { expected = "PENDING_PAYMENT"; next = "PENDING_SHIPMENT"; }
            case "ship" -> { expected = "PENDING_SHIPMENT"; next = "SHIPPED"; }
            case "receive" -> { expected = "SHIPPED"; next = "COMPLETED"; }
            case "cancel" -> { expected = "PENDING_PAYMENT"; next = "CANCELLED"; }
            default -> throw new InvalidOrderException("未知订单操作");
        }
        if (!expected.equals(order.status())) {
            throw new InvalidOrderException("当前订单状态不支持该操作");
        }
        OrderView updated = new OrderView(order.id(), order.itemId(), order.buyerId(),
                order.sellerId(), order.price(), next, order.createdAt());
        boolean changed = jdbcTemplate != null
                ? jdbcTemplate.update("UPDATE orders SET status = ? WHERE id = ? AND status = ?",
                        next, orderId, expected) == 1
                : orders.replace(orderId, order, updated);
        if (!changed) {
            throw new InvalidOrderException("订单状态已变化，请重新查询");
        }
        if ("cancel".equals(action)) {
            releaseReservation(updated);
        }
        return updated;
    }

    private void releaseReservation(OrderView order) {
        try {
            itemClient.release(order.itemId(), order.id());
        } catch (FeignException exception) {
            throw new DependencyUnavailableException("订单已取消，库存释放失败，请重试取消", exception);
        }
    }

    private ItemView fetchItem(String itemId) {
        try {
            ItemView item = itemClient.getItem(itemId);
            if (item == null) {
                throw new DependencyUnavailableException("商品服务返回了空响应");
            }
            return item;
        } catch (FeignException.NotFound exception) {
            throw new InvalidOrderException("商品不存在：" + itemId, exception);
        } catch (FeignException exception) {
            throw new DependencyUnavailableException("商品服务暂时不可用", exception);
        }
    }

    public record OrderView(
            String id,
            String itemId,
            String buyerId,
            String sellerId,
            BigDecimal price,
            String status,
            Instant createdAt) {
    }

    public static class InvalidOrderException extends RuntimeException {

        public InvalidOrderException(String message) {
            super(message);
        }

        public InvalidOrderException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class DependencyUnavailableException extends RuntimeException {

        public DependencyUnavailableException(String message) {
            super(message);
        }

        public DependencyUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class OrderNotFoundException extends RuntimeException {

        public OrderNotFoundException(String orderId) {
            super("订单不存在：" + orderId);
        }
    }

    public static class ForbiddenOrderException extends RuntimeException {
        public ForbiddenOrderException() {
            super("无权操作该订单");
        }
    }
}
