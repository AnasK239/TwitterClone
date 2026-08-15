package com.pm.socialmedia.services.schedulers;

import com.pm.socialmedia.config.FeedAsyncProperties;
import com.pm.socialmedia.models.DeadLetterFeedEvent;
import com.pm.socialmedia.models.FeedEventFailure;
import com.pm.socialmedia.models.ProcessedFeedEvent;
import com.pm.socialmedia.repository.DeadLetterFeedEventRepository;
import com.pm.socialmedia.repository.FeedEventFailureRepository;
import com.pm.socialmedia.repository.ProcessedFeedEventRepository;
import com.pm.socialmedia.services.FeedService;
import com.pm.socialmedia.services.impl.FeedMetricsService;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(value = "SocialFeed.async.enabled" , havingValue = "true" , matchIfMissing = true)
@Getter
@Slf4j
@RequiredArgsConstructor
public class FeedEventWorker {

    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;
    private final ProcessedFeedEventRepository processedFeedEventRepository;
    private final DeadLetterFeedEventRepository deadLetterFeedEventRepository;
    private final FeedEventFailureRepository feedEventFailureRepository;

    private final FeedService feedService;
    private final FeedMetricsService metricsService;

    private final FeedAsyncProperties AsyncProperties;


    @PostConstruct
    public void initializeConsumerGroup(){
        String streamKey = AsyncProperties.getStream().getKey();
        String consumerGroupName = AsyncProperties.getConsumer().getGroup();

        validateConfiguration();
        try{
            StreamInfo.XInfoGroups groups = redisTemplate.opsForStream().groups(streamKey);

            boolean exists = groups.stream().anyMatch(group ->
                    consumerGroupName.equals(group.groupName())
            );

            if(!exists){
                redisTemplate.opsForStream().createGroup(
                        streamKey, ReadOffset.latest(), consumerGroupName
                );
            }

        } catch (RedisSystemException e) {
            log.error("Error initializing consumer group trying to initialize again.. {}", e.getMessage());
            if(isMissingStream(e)){
                createConsumerGroup(streamKey , consumerGroupName);
                return;
            }
            throw e;
        }
    }




    @Scheduled(fixedDelayString = "${SocialFeed.async.consumer.fixed-delay-ms}")
    @Transactional
    public void consumePostEvents() {
        List<MapRecord<String , Object , Object>> records = null;
        String streamKey = AsyncProperties.getStream().getKey();
        String consumerGroupName = AsyncProperties.getConsumer().getGroup();
        String consumerName = AsyncProperties.getConsumer().getName();
        int batchSize = AsyncProperties.getConsumer().getBatchSize();

        try{
            records = redisTemplate.opsForStream().read(
                    Consumer.from(consumerGroupName, consumerName),
                    StreamReadOptions.empty().count(batchSize),
                    StreamOffset.create(streamKey, ReadOffset.lastConsumed())
            );

        }catch (Exception e){
            metricsService.recordServiceError("consume_post_event" , "REDIS_READ_ERROR");
            return;
        }

        if(records == null || records.isEmpty()){
            return;
        }

        for(var record : records){
            processRecord(record , "consume_post_event");
        }

    }

    @Scheduled(fixedDelayString = "${SocialFeed.async.consumer.recover-fixed-delay-ms}")
    @Transactional
    public void recoverPendingPostEvents() {
        List<MapRecord<String , Object , Object>> pendingRecords = null;
        String streamKey = AsyncProperties.getStream().getKey();
        String consumerGroupName = AsyncProperties.getConsumer().getGroup();
        String consumerName = AsyncProperties.getConsumer().getName();
        int batchSize = AsyncProperties.getConsumer().getBatchSize();

        try{
            pendingRecords = redisTemplate.opsForStream().read(

                    Consumer.from(consumerGroupName, consumerName),
                    StreamReadOptions.empty().count(batchSize),
                    StreamOffset.create(streamKey, ReadOffset.from("0"))
            );

        }catch (Exception e){
            metricsService.recordServiceError("recover_post_event" , "REDIS_READ_ERROR");
            return;
        }

        if(pendingRecords == null || pendingRecords.isEmpty()){
            return;
        }

        for(var record : pendingRecords){
            processRecord(record , "recover_post_event");
        }
    }

    @Scheduled(fixedDelayString = "${SocialFeed.async.consumer.reclaim-fixed-delay-ms}")
    @Transactional
    public void reclaimStalePendingPostEvents () {
        if(!AsyncProperties.getConsumer().isReclaimEnabled()){
            return;
        }

        List<MapRecord<String , Object , Object>> claimRecords = claimStalePendingRecords();
        for(var record : claimRecords){
            processRecord(record , "reclaim_post_event");
        }
    }

    private List<MapRecord<String, Object, Object>> claimStalePendingRecords() {
        String streamKey = AsyncProperties.getStream().getKey();
        String consumerGroupName = AsyncProperties.getConsumer().getGroup();
        int reclaimBatchSize = AsyncProperties.getConsumer().getReclaimBatchSize();
        String consumerName = AsyncProperties.getConsumer().getName();
        long reclaimIdleMs = AsyncProperties.getConsumer().getReclaimIdleMs();

        try{
            PendingMessages pendingMessages = redisTemplate.opsForStream()
                    .pending(
                        streamKey,
                        consumerGroupName,
                        Range.unbounded(),
                        reclaimBatchSize
                    );

            if(pendingMessages == null || pendingMessages.isEmpty()){
                return List.of();
            }

            List<RecordId> staleRecordIds = pendingMessages.stream()
                    .filter(this::isClaimedPendingMessage)
                    .map(PendingMessage::getId)
                    .toList();

            if(staleRecordIds.isEmpty()){
                return List.of();
            }

            return redisTemplate.opsForStream().claim(
                    streamKey,
                    consumerGroupName,
                    consumerName,
                    Duration.ofMillis(reclaimIdleMs),
                    staleRecordIds.toArray(new RecordId[0])
            );

        }catch (Exception exception){
            metricsService.recordServiceError("reclaim_post_event" , "REDIS_CLAIM_ERROR");
            return List.of();
        }
    }

    private boolean isClaimedPendingMessage(PendingMessage pendingMessage) {
        if(AsyncProperties.getConsumer().getName().equals(pendingMessage.getConsumerName())){
            return false;
        }

        return pendingMessage.getElapsedTimeSinceLastDelivery().toMillis() >=
                AsyncProperties.getConsumer().getReclaimIdleMs();
    }

    private void processRecord(MapRecord<String, Object, Object> record, String operationName) {
        String streamKey = AsyncProperties.getStream().getKey();
        String consumerGroupName = AsyncProperties.getConsumer().getGroup();

        Map<Object , Object> eventFields = record.getValue();

        String eventId = (String) eventFields.get("eventId");
        String postId = (String) eventFields.get("postId");

        if(eventId == null || postId == null){
            redisTemplate.opsForStream().acknowledge(streamKey, consumerGroupName, record.getId());
            metricsService.recordServiceError(operationName, "MALFORMED_EVENT");
            return;
        }

        try {
            try {
                processedFeedEventRepository.saveAndFlush(new ProcessedFeedEvent(eventId));

            } catch (DataIntegrityViolationException duplicateEvent) {
                redisTemplate.opsForStream().acknowledge(streamKey, consumerGroupName, record.getId());
                return;
            }

            feedService.processPostCreatedEvent(postId);
            clearFailureState(eventId);

            redisTemplate.opsForStream().acknowledge(streamKey, consumerGroupName, record.getId());

        }catch (Exception exception){
            int attemptCount = recordFailedAttempt(eventId , exception);
            metricsService.recordServiceError(operationName, "PROCESSING_ERROR");

            if(attemptCount < AsyncProperties.getConsumer().getMaxProcessingAttempts()){
                metricsService.recordAsyncWorkerRetry(operationName);
                return;
            }

            moveToDeadLetterQueue(record , eventFields , eventId , attemptCount , exception , operationName);
            redisTemplate.opsForStream().acknowledge(streamKey, consumerGroupName, record.getId());

            feedEventFailureRepository.deleteById(eventId);
            metricsService.recordAsyncWorkerDeadLetter(operationName);

        }

    }

    private void clearFailureState(String eventId) {
        feedEventFailureRepository.deleteById(eventId);
    }

    private void moveToDeadLetterQueue(MapRecord<String, Object, Object> record,
                                       Map<Object, Object> eventFields,
                                       String eventId, int attemptCount,
                                       Exception exception, String operationName) {

        String payloadJson = toJson(eventFields);
        String failureReason = shortenErrorMessage(exception);

        deadLetterFeedEventRepository.save(new DeadLetterFeedEvent(
                eventId , record.getId().getValue() ,  payloadJson , failureReason,
                attemptCount
        ));

        try{
            redisTemplate.opsForStream().add(MapRecord.create(
                    AsyncProperties.getConsumer().getDlqStreamKey(),
                    Map.of(
                            "eventId" , eventId ,
                            "sourceRecordId" , record.getId().getValue(),
                            "failureReason" , failureReason,
                            "attemptCount" , String.valueOf(attemptCount),
                            "payloadJson" , payloadJson
                    )
            ));

        } catch (Exception e) {
            metricsService.recordServiceError(operationName, "DLQ_STREAM_PUBLISH_ERROR");
        }
    }

    private String toJson(Map<Object, Object> eventFields) {
        try{
            return objectMapper.writeValueAsString(eventFields);
        } catch (Exception e) {
            return "{\"serializationError\":true}";
        }
    }
    private int recordFailedAttempt(String eventId, Exception exception) {
        FeedEventFailure failureEvent = feedEventFailureRepository.findById(eventId)
                .orElseGet(() -> new FeedEventFailure(eventId));

        int attemptCount = failureEvent.recordFailure(shortenErrorMessage(exception));
        feedEventFailureRepository.saveAndFlush(failureEvent);
        return attemptCount;
    }

    private String shortenErrorMessage(Exception exception) {
        String rawMessage = exception.getMessage() == null
                ? exception.getClass().getSimpleName() : exception.getMessage();

        return rawMessage.length() >= 1000 ? rawMessage.substring(0, 1000) : rawMessage;

    }


    private void createConsumerGroup(String streamKey, String consumerGroupName) {
        RecordId intializeRecordId = redisTemplate.opsForStream().add(
                MapRecord.create(streamKey , Map.of("__system__" , "stream-init"))
        );

        try{
            redisTemplate.opsForStream().createGroup(streamKey , ReadOffset.latest(), consumerGroupName);
        }catch (RedisSystemException e){
            if(!groupAlreadyExists(e)){
                log.error("Error creating consumer group  {}", e.getMessage());
                throw e;
            }
        }finally {
            if(intializeRecordId != null){
                redisTemplate.opsForStream().delete(streamKey , intializeRecordId);
            }
        }
    }

    private boolean groupAlreadyExists(RedisSystemException e) {
        Throwable cause = e.getCause();

        return cause != null
                && cause.getMessage() != null
                && cause.getMessage().contains("BUSYGROUP");
    }

    private boolean isMissingStream(RedisSystemException e) {
        Throwable cause = e.getCause();
        return cause != null && cause.getMessage().contains("ERR no such key");
    }

    private void validateConfiguration() {
        requireText(AsyncProperties.getStream().getKey() , "Socialfeed.async.stream.key");
        requireText(AsyncProperties.getConsumer().getGroup() , "Socialfeed.async.consumer.group");
        requireText(AsyncProperties.getConsumer().getName(),  "Socialfeed.async.consumer.name");
        requireText(AsyncProperties.getConsumer().getDlqStreamKey(), "Socialfeed.async.consumer.dlq-stream-key" );

        if(AsyncProperties.getConsumer().getBatchSize() <= 0){
            throw new IllegalStateException("Socialfeed.async.consumer.batch-size must be greater than 0");
        }
    }

    private void requireText(String value , String propertyName){
        if(value == null || value.isBlank()){
            throw new IllegalStateException("Missing required property " + propertyName);
        }
    }
}
