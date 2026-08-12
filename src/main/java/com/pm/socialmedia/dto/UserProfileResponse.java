package com.pm.socialmedia.dto;

import lombok.Builder;

@Builder
public record UserProfileResponse(
        String id,
        String handle,
        String name,
        String bio,
        boolean isHotUser
) {
}
