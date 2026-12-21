package com.zjgsu.hyh.review;

import feign.FeignException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReviewService {
    private final OrderClient orderClient;
    private final JdbcTemplate jdbcTemplate;

    public ReviewService(OrderClient orderClient, JdbcTemplate jdbcTemplate) {
        this.orderClient = orderClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    public Review create(String userId, String orderId, Integer rating, String comment) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing identity");
        }
        if (orderId == null || orderId.isBlank() || rating == null || rating < 1 || rating > 5
                || comment == null || comment.isBlank() || comment.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid review");
        }
        OrderClient.OrderView order;
        try {
            order = orderClient.getOrder(orderId, userId);
        } catch (FeignException.Forbidden exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not an order participant", exception);
        } catch (FeignException.NotFound exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found", exception);
        } catch (FeignException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Order service unavailable", exception);
        }
        if (!userId.equals(order.buyerId()) && !userId.equals(order.sellerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not an order participant");
        }
        if (!"COMPLETED".equals(order.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order not completed");
        }
        String reviewee = userId.equals(order.buyerId()) ? order.sellerId() : order.buyerId();
        Review review = new Review(UUID.randomUUID().toString(), order.id(), userId, reviewee,
                rating, comment, Instant.now());
        try {
            jdbcTemplate.update("""
                    INSERT INTO reviews (id, order_id, reviewer_id, reviewee_id, rating, comment, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, review.id(), review.orderId(), review.reviewerId(), review.revieweeId(),
                    review.rating(), review.comment(), Timestamp.from(review.createdAt()));
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order already reviewed", exception);
        }
        return review;
    }

    public List<Review> findByUser(String userId) {
        return jdbcTemplate.query("""
                SELECT id, order_id, reviewer_id, reviewee_id, rating, comment, created_at
                FROM reviews WHERE reviewee_id = ? ORDER BY created_at DESC LIMIT 100
                """, (rs, row) -> new Review(rs.getString("id"), rs.getString("order_id"),
                rs.getString("reviewer_id"), rs.getString("reviewee_id"), rs.getInt("rating"),
                rs.getString("comment"), rs.getTimestamp("created_at").toInstant()), userId);
    }

    public RatingSummary ratingSummary(String userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) AS review_count, AVG(rating) AS average_rating FROM reviews WHERE reviewee_id = ?",
                (rs, row) -> new RatingSummary(rs.getLong("review_count"), rs.getBigDecimal("average_rating")), userId);
    }

    public record RatingSummary(long reviewCount, java.math.BigDecimal averageRating) {
    }

    public record Review(String id, String orderId, String reviewerId, String revieweeId,
            int rating, String comment, Instant createdAt) {
    }
}
