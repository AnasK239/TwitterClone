package com.pm.socialmedia.services;

import com.pm.socialmedia.dto.TimelinePageResponse;

public interface FeedService {
    TimelinePageResponse getHomeFeed(String userId, String cursor, int limit);
}
