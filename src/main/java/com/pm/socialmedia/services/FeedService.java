package com.pm.socialmedia.services;

import com.pm.socialmedia.dto.TimelinePageResponse;
import org.springframework.stereotype.Service;

@Service
public interface FeedService {
    TimelinePageResponse getHomeFeed(String userId, String cursor, int limit);
}
