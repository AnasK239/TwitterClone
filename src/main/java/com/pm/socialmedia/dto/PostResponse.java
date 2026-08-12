package com.pm.socialmedia.dto;

import lombok.Builder;

import java.time.Instant;

@Builder
public record PostResponse(
        String id,
        String authorId,
        String authorHandle,
        String authorName,
        String postContent,
        Instant createdAt
) {
}
