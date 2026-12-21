package com.zjgsu.hyh.review;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {
    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewService.Review create(@RequestBody CreateRequest request,
            @RequestHeader("X-User-Id") String userId) {
        return reviewService.create(userId, request.orderId(), request.rating(), request.comment());
    }

    @GetMapping("/users/{userId}")
    public List<ReviewService.Review> findByUser(@PathVariable String userId) {
        return reviewService.findByUser(userId);
    }

    @GetMapping("/users/{userId}/summary")
    public ReviewService.RatingSummary ratingSummary(@PathVariable String userId) {
        return reviewService.ratingSummary(userId);
    }

    public record CreateRequest(String orderId, Integer rating, String comment) {
    }
}
