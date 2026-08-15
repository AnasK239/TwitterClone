package com.pm.socialmedia.services.schedulers;

import com.pm.socialmedia.models.OutboxEvent;
import com.pm.socialmedia.models.OutboxEventStatus;
import com.pm.socialmedia.repository.OutboxEventRepository;
import com.pm.socialmedia.services.impl.FeedMetricsService;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(value = "SocialFeed.async.enabled" , havingValue = "true" , matchIfMissing = true)
@Getter
public class FeedEventOutboxPublisher {
    private final StringRedisTemplate redisTemplate;
    private final OutboxEventRepository outboxEventRepository;
    private final FeedMetricsService metricsService;
    private final String streamKey;
    private final int publishBatchSize;
    private final int maxAttempts;


    public FeedEventOutboxPublisher(
            StringRedisTemplate redisTemplate,
            OutboxEventRepository outboxEventRepository,
            FeedMetricsService metricsService,
            @Value("${SocialFeed.async.stream.key}") String streamKey,
            @Value("${SocialFeed.async.publisher.batch-size}") int publishBatchSize,
            @Value("${SocialFeed.async.publisher.max-attempts}") int maxAttempts
    ) {
        this.redisTemplate = redisTemplate;
        this.outboxEventRepository = outboxEventRepository;
        this.metricsService = metricsService;
        this.streamKey = streamKey;
        this.publishBatchSize = publishBatchSize;
        this.maxAttempts = maxAttempts;
    }

    @Scheduled(fixedDelayString = "${SocialFeed.async.publisher.fixed-delay-ms}")
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> pendingEvents = outboxEventRepository
                .findByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                        OutboxEventStatus.PENDING,
                        Instant.now(),
                        PageRequest.of(0, publishBatchSize)
                );

        for(var event : pendingEvents) {
            try{
                Map<String , String> fields = new HashMap<>();
                fields.put("eventId", event.getId());
                fields.put("eventType" , event.getEventType().name());
                fields.put("postId" , event.getPostId());
                fields.put("authorId" , event.getAuthorId());
                fields.put("hotUser" , String.valueOf(event.isHotUser()));
                fields.put("occurredAtEpochMillis" , String.valueOf(event.getOccurredAt().toEpochMilli()));

                redisTemplate.opsForStream().add(MapRecord.create(streamKey , fields));
                event.markPublished();
            } catch (Exception e) {
                long delaySeconds = getDelaySeconds(event);
                event.scheduleRetry(Instant.now().plusSeconds(delaySeconds), maxAttempts);
                metricsService.recordServiceError("publish_outbox_event" , "REDIS_ERROR");
            }
        }
    }

    private static long getDelaySeconds(OutboxEvent event) {
        int nextAttempt = event.getAttemptCount() + 1;
        return Math.min(300 , 1L << Math.min(10 , nextAttempt));
    }
}
