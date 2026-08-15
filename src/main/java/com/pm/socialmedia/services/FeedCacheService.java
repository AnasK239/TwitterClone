package com.pm.socialmedia.services;

import com.pm.socialmedia.dto.FeedItemResponse;
import com.pm.socialmedia.dto.TimelinePageResponse;
import org.springframework.stereotype.Service;

import java.util.Optional;


public interface FeedCacheService {
    public static int DEFAULT_PAGE_SIZE = 5;

    Optional<TimelinePageResponse> getHomeFeed(String userId);

    void cacheHomeFeed(TimelinePageResponse homeFeed);

    void evictHomeFeed(String followerId);

    void prependToHomeFeed(String viewerId, FeedItemResponse item);
}
