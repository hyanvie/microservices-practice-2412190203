CREATE TABLE IF NOT EXISTS reviews (
    id VARCHAR(36) PRIMARY KEY,
    order_id VARCHAR(36) NOT NULL,
    reviewer_id VARCHAR(64) NOT NULL,
    reviewee_id VARCHAR(64) NOT NULL,
    rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment VARCHAR(500) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    UNIQUE KEY uk_order_reviewer (order_id, reviewer_id),
    INDEX idx_reviewee_created (reviewee_id, created_at)
);
