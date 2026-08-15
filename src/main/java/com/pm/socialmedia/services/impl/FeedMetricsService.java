package com.pm.socialmedia.services.impl;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class FeedMetricsService {

    private final MeterRegistry meterRegistry;

    public long startTimer(){
        return System.nanoTime();
    }

    public void recordHomeFeedRequest(
            long startedAtNanos, String cacheOutcome,
            String mergeMode, boolean hasNextCursor,
            int itemsReturned
    ){
        Timer.builder("feed.feed.home.latency")
                .description("Timer to record home feed request latency")
                .tag("cache-outcome", cacheOutcome)
                .tag("merge-mode", mergeMode)
                .register(meterRegistry)
                .record(System.nanoTime() - startedAtNanos , TimeUnit.NANOSECONDS);

        Counter.builder("feed.feed.home.requests")
                .description("Number of Home feed requests")
                .tag("cache-outcome", cacheOutcome)
                .tag("merge-mode", mergeMode)
                .register(meterRegistry)
                .increment();

        DistributionSummary.builder("feed.feed.home.items_returned")
                .description("Amount of Home feed returned items")
                .baseUnit("items")
                .register(meterRegistry)
                .record(itemsReturned);

        if(hasNextCursor){
            meterRegistry.counter("feed.feed.home.next_cursor").increment();
        }
    }

    public void recordHomeFeedRequestedPageSize(int requestLimit , int normalizedPageSize){
        DistributionSummary.builder("feed.feed.home.requested_page_size")
                .description("Requested & Normalized Home feed page sizes")
                .baseUnit("items")
                .tag("requested_limit", String.valueOf(requestLimit))
                .register(meterRegistry)
                .record(normalizedPageSize);
    }


    public void recordHomeFeedCacheLookup(String cacheOutcome){
        meterRegistry.counter("feed.feed.cache_lookup" , "outcome" , cacheOutcome)
                .increment();
    }

    public void recordHomeFeedMerge(
            String mode , int baseItemsUsed, int hotItemsUsed){
        meterRegistry.counter("feed.feed.home.merge" , "mode" , mode).increment();
        meterRegistry.summary("feed.feed.home.merge.base_items").record(baseItemsUsed);
        meterRegistry.summary("feed.feed.home.merge.hot_items").record(hotItemsUsed);
    }

    public void recordUserFeedRequest(
            long startedAtNanos, boolean hasNextCursor,
            int itemsReturned
    ){
        Timer.builder("feed.feed.user.latency")
                .description("Timer to record user feed request latency")
                .register(meterRegistry)
                .record(System.nanoTime() - startedAtNanos , TimeUnit.NANOSECONDS);

        Counter.builder("feed.feed.user.requests")
                .description("Number of User feed requests")
                .register(meterRegistry)
                .increment();

        DistributionSummary.builder("feed.feed.user.items_returned")
                .description("Amount of User feed returned items")
                .baseUnit("items")
                .register(meterRegistry)
                .record(itemsReturned);

        if(hasNextCursor){
            meterRegistry.counter("feed.feed.user.next_cursor").increment();
        }
    }

    public void recordUserFeedRequestedPageSize(int requestLimit , int normalizedPageSize){
        DistributionSummary.builder("feed.feed.user.requested_page_size")
                .description("Requested & Normalized user feed page sizes")
                .baseUnit("items")
                .tag("requested_limit", String.valueOf(requestLimit))
                .register(meterRegistry)
                .record(normalizedPageSize);
    }

    public void recordFollowRequest(
            long startedAtNanos, String action , boolean isCreatedRelation
    ){
        Timer.builder("feed.follows.latency")
                .description("Timer to record follow/unfollow request latency")
                .tag("action", action)
                .tag("changed-state" , String.valueOf(isCreatedRelation))
                .register(meterRegistry)
                .record(System.nanoTime() - startedAtNanos , TimeUnit.NANOSECONDS);

        Counter.builder("feed.follows.requests")
                .description("Amount of follow/unfollow requests")
                .tag("action", action)
                .tag("changed-state" , String.valueOf(isCreatedRelation))
                .register(meterRegistry)
                .increment();
    }

    public void recordServiceError(String operation , String statusCode){
        Counter.builder("feed.service.errors")
                .description("Number of service-level errors by operation and status")
                .tag("operation", operation)
                .tag("statusCode", statusCode)
                .register(meterRegistry)
                .increment();
    }

    public void recordDeliveryPath(String deliveryPath){
        meterRegistry.counter("feed.feed.delivery.path", "path", deliveryPath)
                .increment();
    }

    public void recordCacheMutation(String action){
        meterRegistry.counter("feed.feed.cache.mutations" , "action",action).increment();
    }

    public void recordPostCreation(long startTimeNanos , String authorType , String idempotencyOutcome){
        Timer.builder("feed.feed.posts.create.latency")
                .description("Timer to record post creation latency")
                .tag("author_type", authorType)
                .tag("idempotency_outcome", idempotencyOutcome)
                .register(meterRegistry)
                .record(System.nanoTime() - startTimeNanos , TimeUnit.NANOSECONDS);

        Counter.builder("feed.posts.create.requests")
                .description("Amount of post creation requests")
                .tag("author_type", authorType)
                .tag("idempotency_outcome" , idempotencyOutcome)
                .register(meterRegistry)
                .increment();
    }

    public void recordAsyncWorkerRetry(String operationName) {
        meterRegistry.counter("feed.feed.async.worker.retries" , "operation", operationName).increment();
    }

    public void recordAsyncWorkerDeadLetter(String operationName) {
        meterRegistry.counter("feed.feed.async.worker.dead_letter" , "operation", operationName).increment();
    }
}
