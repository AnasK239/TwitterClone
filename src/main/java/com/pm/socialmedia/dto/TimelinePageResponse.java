package com.pm.socialmedia.dto;

import java.util.List;

public record TimelinePageResponse(
        String timeLineOwnerId,
        TimeLineMode mode,
        int totalItems,
        List<FeedItemResponse> feedItems ,
        String nextCursor
) {
}
