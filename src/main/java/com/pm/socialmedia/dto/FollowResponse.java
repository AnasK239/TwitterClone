package com.pm.socialmedia.dto;

import lombok.Builder;

@Builder
public record FollowResponse(
        String followerId,
        String targetUserId,
        boolean isFollowing,
        int totalFollowing
) {
}
