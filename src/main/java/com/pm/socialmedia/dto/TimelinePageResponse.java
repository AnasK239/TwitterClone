package com.pm.socialmedia.dto;

import lombok.Builder;

import java.util.List;

@Builder
public record TimelinePageResponse(
        String timeLineOwnerId,
        TimeLineMode mode,
        int totalItems,
        List<FeedItemResponse> feedItems ,
        String nextCursor
) {
}
