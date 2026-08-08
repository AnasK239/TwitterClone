package com.pm.socialmedia.dto;

import java.time.Instant;

public record FeedItemResponse(
        String postId,
        String authorId,
        String authorHandle,
        String content,
        Instant createdAt,
        double rankingScore,
        String deliveryStrategy,
        String rankingReason
) {
}
