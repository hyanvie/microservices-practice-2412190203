package com.zjgsu.hyh.service;

import java.math.BigDecimal;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.Locale;
import java.util.Comparator;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ItemService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ItemService.class);
    private final Map<String, ItemView> items = new ConcurrentHashMap<>();
    private final Map<String, String> reservations = new ConcurrentHashMap<>();
    private final JdbcTemplate jdbcTemplate;

    public ItemService() {
        this.jdbcTemplate = null;
        items.put("item-1001", new ItemView("item-1001", "Java 编程教材", new BigDecimal("35.00"), "seller-1001", true));
        items.put("item-1002", new ItemView("item-1002", "无线鼠标", new BigDecimal("28.50"), "seller-1002", true));
    }

    @Autowired
    public ItemService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public ItemView getItem(String itemId) {
        LOGGER.debug("item-service request itemId={}", itemId);
        if (jdbcTemplate != null) {
            return jdbcTemplate.query(
                    "SELECT id, title, price, seller_id, on_sale FROM items WHERE id = ?",
                    (resultSet, rowNum) -> new ItemView(
                            resultSet.getString("id"),
                            resultSet.getString("title"),
                            resultSet.getBigDecimal("price"),
                            resultSet.getString("seller_id"),
                            resultSet.getBoolean("on_sale")),
                    itemId).stream().findFirst().orElseThrow(() -> new ItemNotFoundException(itemId));
        }
        ItemView item = items.get(itemId);
        if (item == null) {
            throw new ItemNotFoundException(itemId);
        }
        return item;
    }

    public List<ItemView> search(String keyword) {
        String term = keyword == null ? "" : keyword.strip();
        if (term.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Keyword too long");
        }
        if (jdbcTemplate != null) {
            return jdbcTemplate.query(
                    "SELECT id, title, price, seller_id, on_sale FROM items "
                            + "WHERE on_sale = TRUE AND (? = '' OR LOCATE(LOWER(?), LOWER(title)) > 0) ORDER BY id LIMIT 100",
                    (rs, row) -> new ItemView(rs.getString("id"), rs.getString("title"),
                            rs.getBigDecimal("price"), rs.getString("seller_id"), rs.getBoolean("on_sale")), term, term);
        }
        return items.values().stream().filter(ItemView::onSale)
                .filter(item -> item.title().toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT)))
                .sorted(Comparator.comparing(ItemView::id)).limit(100).toList();
    }

    public ItemView publish(String sellerId, String title, BigDecimal price) {
        if (sellerId == null || sellerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing identity");
        }
        if (title == null || title.isBlank() || title.length() > 120 || price == null
                || price.signum() <= 0 || price.scale() > 2 || price.compareTo(new BigDecimal("9999999999.99")) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid title or price");
        }
        ItemView item = new ItemView(UUID.randomUUID().toString(), title.strip(), price, sellerId, true);
        if (jdbcTemplate != null) {
            jdbcTemplate.update("INSERT INTO items (id, title, price, seller_id, on_sale) VALUES (?, ?, ?, ?, TRUE)",
                    item.id(), item.title(), item.price(), sellerId);
        } else {
            items.put(item.id(), item);
        }
        return item;
    }

    /** Inventory reserved by an order cannot be manually relisted. */
    @Transactional
    public synchronized ItemView changeAvailability(String id, String sellerId, boolean onSale) {
        ItemView item = getItem(id);
        if (!item.sellerId().equals(sellerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not the item owner");
        }
        if (jdbcTemplate != null) {
            jdbcTemplate.queryForObject("SELECT id FROM items WHERE id = ? FOR UPDATE", String.class, id);
            Integer reserved = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM item_reservations WHERE item_id = ?", Integer.class, id);
            if (reserved != null && reserved > 0) {
                throw new ItemUnavailableException(id);
            }
            jdbcTemplate.update("UPDATE items SET on_sale = ? WHERE id = ?", onSale, id);
        } else {
            if (reservations.containsKey(id)) {
                throw new ItemUnavailableException(id);
            }
            items.put(id, item.withOnSale(onSale));
        }
        return getItem(id);
    }

    public synchronized ItemView reserve(String itemId) {
        ItemView item = getItem(itemId);
        if (!item.onSale()) {
            throw new ItemUnavailableException(itemId);
        }
        ItemView reserved = item.withOnSale(false);
        if (jdbcTemplate != null) {
            int updated = jdbcTemplate.update(
                    "UPDATE items SET on_sale = FALSE WHERE id = ? AND on_sale = TRUE",
                    itemId);
            if (updated == 0) {
                throw new ItemUnavailableException(itemId);
            }
            return reserved;
        }
        items.put(itemId, reserved);
        return reserved;
    }

    @Transactional
    public synchronized ItemView reserveForOrder(String itemId, String orderId) {
        if (jdbcTemplate != null) {
            ItemView item = reserve(itemId);
            jdbcTemplate.update("INSERT INTO item_reservations (item_id, order_id) VALUES (?, ?)", itemId, orderId);
            return item;
        }
        ItemView item = reserve(itemId);
        reservations.put(itemId, orderId);
        return item;
    }

    @Transactional
    public synchronized void releaseForOrder(String itemId, String orderId) {
        if (jdbcTemplate != null) {
            int deleted = jdbcTemplate.update("DELETE FROM item_reservations WHERE item_id = ? AND order_id = ?",
                    itemId, orderId);
            if (deleted == 1) {
                jdbcTemplate.update("UPDATE items SET on_sale = TRUE WHERE id = ?", itemId);
            }
        } else if (reservations.remove(itemId, orderId)) {
            items.computeIfPresent(itemId, (id, item) -> item.withOnSale(true));
        }
    }

    public record ItemView(String id, String title, BigDecimal price, String sellerId, boolean onSale) {

        public ItemView withOnSale(boolean value) {
            return new ItemView(id, title, price, sellerId, value);
        }
    }

    public static class ItemNotFoundException extends RuntimeException {

        public ItemNotFoundException(String itemId) {
            super("商品不存在：" + itemId);
        }
    }

    public static class ItemUnavailableException extends RuntimeException {

        public ItemUnavailableException(String itemId) {
            super("商品当前不可购买：" + itemId);
        }
    }
}
