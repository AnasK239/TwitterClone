package com.pm.socialmedia.dto;

import lombok.Builder;

import java.time.Instant;

@Builder
public record FeedItemResponse(
        String postId,
        String authorId,
        String authorHandle,
        String authorName,
        String content,
        Instant createdAt,
        double rankingScore,
        String deliveryStrategy,
        String rankingReason
) {
}
