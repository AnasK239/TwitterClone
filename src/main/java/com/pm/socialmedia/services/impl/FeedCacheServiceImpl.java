package com.pm.socialmedia.services.impl;

import com.pm.socialmedia.dto.FeedItemResponse;
import com.pm.socialmedia.dto.TimelinePageResponse;
import com.pm.socialmedia.services.FeedCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class FeedCacheServiceImpl implements FeedCacheService {

    private static final Duration HOME_FEED_TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redisTemplate;

    private final FeedMetricsService metricsService;

    private final ObjectMapper objectMapper;

    @Override
    public Optional<TimelinePageResponse> getHomeFeed(String userId) {
        try {
            String payload = redisTemplate.opsForValue().get(createHomeFeedKey(userId));

            if(payload != null) {
                return Optional.of(objectMapper.readValue(payload, TimelinePageResponse.class));
            }
            return Optional.empty();

        }catch (Exception e) {
            log.info("Error getting home feed from REDIS cache for {}, {}", userId , e.getMessage());
            return Optional.empty();
        }

    }

    public void cacheHomeFeed(TimelinePageResponse homeFeed) {
        metricsService.recordCacheMutation("cache_home_page");

        try{
            String payload = objectMapper.writeValueAsString(homeFeed);
            String redisKey = createHomeFeedKey(homeFeed.timeLineOwnerId());

            redisTemplate.opsForValue().set(redisKey, payload , HOME_FEED_TTL);
        }catch (Exception e) {
            log.info("Error while caching home feed for {}, {}", homeFeed.timeLineOwnerId(), e.getMessage());
        }
    }

    @Override
    public void evictHomeFeed(String followerId) {
        try{
            redisTemplate.delete(createHomeFeedKey(followerId));
            metricsService.recordCacheMutation("evict_home_page");
        }catch (Exception e) {
            log.info("Error while removing cached home feed for user with id {}, {}", followerId, e.getMessage());
        }
    }

    @Override
    public void prependToHomeFeed(String userId, FeedItemResponse item) {
        try{
            Optional<TimelinePageResponse> cachedFeed = getHomeFeed(userId);
            if(cachedFeed.isEmpty()) {
                return;
            }

            TimelinePageResponse existingFeed = cachedFeed.get();

            List<FeedItemResponse> updatedFeedItems = new ArrayList<>();
            updatedFeedItems.add(item);

            existingFeed.feedItems().stream()
                    .filter(existingItem -> !existingItem.postId().equals(item.postId()))
                    .forEach(updatedFeedItems::add);

            if(updatedFeedItems.size() > DEFAULT_PAGE_SIZE) {
                updatedFeedItems = updatedFeedItems.subList(0, DEFAULT_PAGE_SIZE);
            }

            String nextFeedCursor =
                    (existingFeed.totalItems() + 1 > updatedFeedItems.size() && !updatedFeedItems.isEmpty())
                            ? FeedCursorCodec.encodeItem(updatedFeedItems.get(updatedFeedItems.size() - 1))
                            : null;

            cacheHomeFeed(TimelinePageResponse.builder()
                            .feedItems(updatedFeedItems)
                            .timeLineOwnerId(existingFeed.timeLineOwnerId())
                            .mode(existingFeed.mode())
                            .totalItems(existingFeed.totalItems() + 1)
                            .nextCursor(nextFeedCursor)
                            .build()
            );

            metricsService.recordCacheMutation("prepend");

        } catch (Exception e) {
            log.info("Error prepending home feed for {}, {}", userId, e.getMessage());
            e.printStackTrace();
        }
    }


    private String createHomeFeedKey(String userId) {
        return "home:feed:" + userId;
    }
}
