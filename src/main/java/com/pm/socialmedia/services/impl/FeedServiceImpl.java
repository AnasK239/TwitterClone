package com.pm.socialmedia.services.impl;

import com.pm.socialmedia.dto.TimelinePageResponse;
import com.pm.socialmedia.services.FeedService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class FeedServiceImpl implements FeedService {

    @Override
    public TimelinePageResponse getHomeFeed(String userId, String cursor, int limit) {
        return null;
    }
}
