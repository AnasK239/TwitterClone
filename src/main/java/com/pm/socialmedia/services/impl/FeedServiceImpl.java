package com.pm.socialmedia.services.impl;

import com.pm.socialmedia.dto.*;
import com.pm.socialmedia.models.*;
import com.pm.socialmedia.repository.FollowRelationRepository;
import com.pm.socialmedia.repository.PostCreationRequestRepository;
import com.pm.socialmedia.repository.PostRepository;
import com.pm.socialmedia.repository.UserProfileRepository;
import com.pm.socialmedia.services.FeedCacheService;
import com.pm.socialmedia.services.FeedEventOutboxService;
import com.pm.socialmedia.services.FeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;


@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class FeedServiceImpl implements FeedService {

    private static final Comparator<FeedItemResponse> FEED_COMPARATOR
            = Comparator.comparing(FeedItemResponse::createdAt)
            .thenComparing(FeedItemResponse::postId)
            .reversed();

    private final FeedMetricsService metricsService;
    private final FeedCacheService cacheService;
    private final UserProfileRepository userProfileRepository;
    private final FollowRelationRepository followRelationRepository;
    private final PostRepository postRepository;
    private final PostCreationRequestRepository postCreationRequestRepository;
    private final FeedEventOutboxService feedEventOutboxService;

    @Override
    public TimelinePageResponse getHomeFeed(String userId, String cursor, int limit) {

        long startTimeNanos = metricsService.startTimer();
        int pageSize = normalizedLimit(limit);
        metricsService.recordHomeFeedRequestedPageSize(limit , pageSize);

        try{
            UserProfile viewer = userProfileRepository.findById(userId).orElseThrow(()->
                    new ResponseStatusException(HttpStatus.NOT_FOUND , "User not found"));

            FeedCursorCodec.FeedCursor pageCursor = FeedCursorCodec.parseCursor(cursor);

            VisibleAuthors visibleAuthors = getVisibleAuthors(viewer);

            NormalFeedSlice normalSlice = getNormalHomeFeedSlice(
                    viewer.getId() , visibleAuthors.normalAuthorIds(),
                    pageCursor , pageSize
            );

            FeedSlice hotSlice = getHotHomeFeedSlice(
                    viewer.getId(), visibleAuthors.hotAuthorIds(),
                    pageCursor , pageSize
            );

            int totalItems = Math.toIntExact(postRepository.countByAuthorIdIn(visibleAuthors.allAuthorIds()));

            TimelinePageResponse response = mergeHomeFeedSlices(userId, totalItems , pageSize , normalSlice , hotSlice);

            String mergeMode = determineMergeMode(normalSlice.slice() , hotSlice);
            metricsService.recordHomeFeedRequest(startTimeNanos , normalSlice.cacheOutcome,
                    mergeMode , response.nextCursor() != null,
                    response.feedItems().size()
            );
            return response;

        }catch (ResponseStatusException e){
            metricsService.recordServiceError("get_home_feed" , e.getStatusCode().toString());
            throw  e;
        }
    }

    @Override
    public TimelinePageResponse getUserFeed(String userId, String cursor, int limit) {
        long startTimeNanos = metricsService.startTimer();
        int pageSize = normalizedLimit(limit);

        metricsService.recordUserFeedRequestedPageSize(limit , pageSize);

        try{
            UserProfile user = userProfileRepository.findById(userId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "User not found")
            );

            FeedCursorCodec.FeedCursor pageCursor = FeedCursorCodec.parseCursor(cursor);
            List<Post> userPosts = fetchUserFeedPosts(userId , pageCursor , pageSize+1);

            int totalItems = Math.toIntExact(postRepository.countByAuthorId(userId));
            TimelinePageResponse response = buildTimeLinePage(
                    userId, TimeLineMode.USER_TIMELINE, userPosts, totalItems , pageSize
            );

            metricsService.recordUserFeedRequest(startTimeNanos, response.nextCursor() != null ,
                    response.feedItems().size()
            );

            return response;

        }catch (ResponseStatusException e){
            metricsService.recordServiceError("get_user_feed" , e.getStatusCode().toString());
            throw e;
        }
    }

    @Override
    public List<UserProfileResponse> getUsers() {
        return userProfileRepository.findAll(Sort.by("id")).stream()
                .map(this::toUserProfileResponse)
                .toList();
    }

    @Override
    public FollowingResponse getFollowing(String followerId) {
        userProfileRepository.findById(followerId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "User not found")
        );

        List<String> targetUserIds = followRelationRepository.findByFollowerId(followerId).stream()
                .map(fr -> fr.getTargetUser().getId())
                .toList();

        return FollowingResponse.builder()
                .followerId(followerId)
                .targetUserIds(targetUserIds)
                .totalFollowing(targetUserIds.size())
                .build();
    }

    @Override
    @Transactional
    public FollowResponse follow(String followerId, String targetUserId) {
        long startTimeNanos = metricsService.startTimer();
        try{
            validateFollowRequest(followerId, targetUserId);
            UserProfile follower = userProfileRepository.findById(followerId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "User not found")
            );
            UserProfile targetUser = userProfileRepository.findById(targetUserId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "Target User not found")
            );

            FollowRelationId followRelationId = new FollowRelationId(followerId , targetUser.getId());

            boolean createdRelation = false;

            if(!followRelationRepository.existsById(followRelationId)){
                followRelationRepository.save(new FollowRelation(follower , targetUser));
                createdRelation = true;
            }

            int totalFollowing = Math.toIntExact(followRelationRepository.countByFollowerId(followerId));

            cacheService.evictHomeFeed(followerId);
            metricsService.recordFollowRequest(startTimeNanos , "Follow" , createdRelation);

            return FollowResponse.builder()
                    .followerId(followerId)
                    .targetUserId(targetUser.getId())
                    .isFollowing(true)
                    .totalFollowing(totalFollowing)
                    .build();

        }catch (ResponseStatusException e){
            metricsService.recordServiceError("follow" , e.getStatusCode().toString());
            throw e;
        }
    }

    @Override
    @Transactional
    public FollowResponse unfollow(String followerId, String targetUserId) {
        long startTimeNanos = metricsService.startTimer();
        try{
            validateFollowRequest(followerId, targetUserId);

            UserProfile follower = userProfileRepository.findById(followerId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "User not found")
            );
            UserProfile targetUser = userProfileRepository.findById(targetUserId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "Target User not found")
            );

            FollowRelationId followRelationId = new FollowRelationId(followerId , targetUser.getId());

            boolean relationExists = followRelationRepository.existsById(followRelationId);

            if(relationExists){
                followRelationRepository.deleteById(followRelationId);
                cacheService.evictHomeFeed(followerId);
                metricsService.recordFollowRequest(startTimeNanos , "Unfollow" , relationExists);
            }else{
                throw new ResponseStatusException(HttpStatus.NOT_FOUND , "User already unfollowed");
            }

            int totalFollowing = Math.toIntExact(followRelationRepository.countByFollowerId(followerId));

            return FollowResponse.builder()
                    .followerId(followerId)
                    .targetUserId(targetUser.getId())
                    .isFollowing(false)
                    .totalFollowing(totalFollowing)
                    .build();

        }catch (ResponseStatusException e){
            metricsService.recordServiceError("unfollow" , e.getStatusCode().toString());
            throw e;
        }
    }

    @Override
    @Transactional
    public PostResponse createPost(String authorId, String content, String idempotencyKey) {
        long startTimeNanos = metricsService.startTimer();
        UserProfile author = userProfileRepository.findById(authorId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND , "User not found")
        );

        String authorType = author.isHotUser() ? "hot" : "normal";
        String normalizedContent = content.trim();

        try{
            String requestHash = hashCreatePostRequest(authorId , normalizedContent);

            IdempotencyPostAttempt attempt = resolveCreatePostAttempt(
                    authorId , idempotencyKey , requestHash
            );

            if(attempt.replayedResponse.isPresent()){
                metricsService.recordPostCreation(startTimeNanos , authorType , "replayed response");
                return attempt.replayedResponse.get();
            }

            if(attempt.isProgress()){
                metricsService.recordPostCreation(startTimeNanos , authorType , "in_progress");
                throw new ResponseStatusException(HttpStatus.CONFLICT , "Post creation already in progress");
            }

            Post post = postRepository.save(new Post(
                    UUID.randomUUID().toString(),
                    author,
                    normalizedContent
            ));

            feedEventOutboxService.enqueuePostCreated(post);

            attempt.requestRecord().orElseThrow().markAsSuccessful(post.getId());

            metricsService.recordPostCreation(startTimeNanos , authorType , "new");

            return toPostResponse(post);

        }catch (ResponseStatusException e){
            if(e.getStatusCode().equals(HttpStatus.CONFLICT)
            && e.getReason() != null
            && e.getReason().contains("Idempotency Key")
            ){
                metricsService.recordPostCreation(startTimeNanos , authorType , "conflict");
            }

            metricsService.recordServiceError("create_post" , e.getStatusCode().toString());
            throw e;
        }
    }


    @Override
    @Transactional
    public void processPostCreatedEvent(String postId) {
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND , "Post not found for async propagation"));

        applyDeliveryStrategy(post);

    }

    private void applyDeliveryStrategy(Post post) {
        if(post.getAuthor().isHotUser()){
            metricsService.recordDeliveryPath("hybrid_pull");
            return;
        }

        metricsService.recordDeliveryPath("fan_out_on_write");
        String postAuthorId = post.getAuthor().getId();

        for (String viewerId : getAffectedViewerIds(postAuthorId)) {

            Optional<UserProfile> viewerProfile = userProfileRepository.findById(viewerId);
            if (viewerProfile.isPresent()) {

                Set<String> visibleAuthorIds = getVisibleAuthors(viewerProfile.get()).allAuthorIds;
                FeedItemResponse item = toFeedItem(post, viewerId , visibleAuthorIds);
                cacheService.prependToHomeFeed(viewerId , item);
            }
        }

    }

    private Set<String> getAffectedViewerIds(String authorId) {
        Set<String> viewerIds = new TreeSet<>();
        viewerIds.add(authorId);
        followRelationRepository.findByTargetUserId(authorId)
                .forEach(followRelation -> viewerIds.add(followRelation.getFollower().getId()));

        return viewerIds;
    }

    private IdempotencyPostAttempt resolveCreatePostAttempt(String authorId, String idempotencyKey, String requestHash) {
        Optional<PostCreationRequest> existingRequest =
                postCreationRequestRepository.findByUserIdAndIdempotencyKey(authorId, idempotencyKey);

        if(existingRequest.isPresent()){
            return handleExistingCreatePostRequest(existingRequest.get() , requestHash);
        }

        try{
            PostCreationRequest request = new PostCreationRequest(authorId , idempotencyKey , requestHash);
            postCreationRequestRepository.saveAndFlush(request);
            return new IdempotencyPostAttempt(
                    Optional.of(request),
                    Optional.empty(),
                    false
            );

        } catch (DataIntegrityViolationException e){
            PostCreationRequest existingRecord = postCreationRequestRepository
                    .findByUserIdAndIdempotencyKey(authorId , idempotencyKey)
                    .orElseThrow(()-> e);

            return handleExistingCreatePostRequest(existingRecord , requestHash);
        }
    }

    private IdempotencyPostAttempt handleExistingCreatePostRequest(PostCreationRequest existingRecord, String requestHash) {
        PostCreationRequest validatedRecord = validateAndReuseCreatePostRequest(existingRecord , requestHash);

        return switch(validatedRecord.getStatus()){
            case SUCCESSFUL -> new IdempotencyPostAttempt(
                    Optional.empty(),
                    Optional.of( getPost(validatedRecord.getPostId()) ),
                    false
            );

            case IN_PROGRESS -> new IdempotencyPostAttempt(
                    Optional.empty(),
                    Optional.empty(),
                    true
            );
        };
    }

    public PostResponse getPost(String postId) {
        return postRepository.findById(postId)
                .map(this::toPostResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Post not found"));
    }



    private PostResponse toPostResponse(Post post) {
        UserProfile author = post.getAuthor();
        return PostResponse.builder()
                .id(post.getId())
                .authorId(author.getId())
                .authorName(author.getName())
                .authorHandle(author.getHandle())
                .postContent(post.getContent())
                .createdAt(post.getCreatedAt())
                .build();
    }

    private PostCreationRequest validateAndReuseCreatePostRequest(PostCreationRequest existingRecord, String requestHash) {
        if(!existingRecord.getRequestHash().equals(requestHash)){
            throw new ResponseStatusException(HttpStatus.CONFLICT , "Idempotency key already used for a different request");
        }
        return existingRecord;
    }

    private String hashCreatePostRequest(String authorId, String normalizedContent) {
        MessageDigest digest;
        try{
            digest = MessageDigest.getInstance("SHA-256");
        }catch (NoSuchAlgorithmException e){
            throw new IllegalStateException("SHA-256 algorithm not available" , e);
        }

        byte[] hash = digest.digest((authorId + "\n" + normalizedContent).getBytes(StandardCharsets.UTF_8));
        StringBuilder builder = new StringBuilder(hash.length * 2);
        for(byte hashByte : hash){
            builder.append(String.format("%02x", hashByte));
        }
        return builder.toString();
    }

    private void validateFollowRequest(String followerId , String targetUserId) {
        if(followerId.equals(targetUserId)){
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST , "Users cannot follow themselves");
        }
    }
    private UserProfileResponse toUserProfileResponse(UserProfile userProfile) {
        return  UserProfileResponse.builder()
                .id(userProfile.getId())
                .handle(userProfile.getHandle())
                .name(userProfile.getName())
                .bio(userProfile.getBio())
                .isHotUser(userProfile.isHotUser())
                .build();
    }

    private TimelinePageResponse buildTimeLinePage(String timeLineOwnerId, TimeLineMode mode, List<Post> userPosts, int totalItems, int pageSize) {

        boolean hasMore = userPosts.size() > pageSize;
        List<Post> pagePosts = hasMore ? userPosts.subList(0, pageSize) : userPosts;

        List<FeedItemResponse> pageItems = pagePosts.stream()
                .map(post -> toFeedItem(post , timeLineOwnerId ,  Set.of(timeLineOwnerId)))
                .toList();

        String nextCursor = hasMore && !pageItems.isEmpty()
                ? FeedCursorCodec.encodeItem(pageItems.get(pageItems.size()-1)) : null;

        return new TimelinePageResponse(timeLineOwnerId, mode , totalItems , pageItems , nextCursor);
    }

    private List<Post> fetchUserFeedPosts(String userId, FeedCursorCodec.FeedCursor pageCursor, int pageSize) {
        PageRequest pageRequest = PageRequest.of(0 , pageSize);

        if(pageCursor == null){
            return postRepository.findByAuthorIdOrderByCreatedAtDescIdDesc(userId, pageRequest);
        }

        return  postRepository.findUserFeedPageAfterCursor(userId , pageCursor.createdAt()
                        , pageCursor.postId()
                        , pageRequest
                );
    }

    private TimelinePageResponse mergeHomeFeedSlices(String userId, int totalItems,
                                                     int pageSize, NormalFeedSlice normalSlice, FeedSlice hotSlice) {


        List<FeedItemResponse> mergedItems = new ArrayList<>(pageSize+1);

        List<FeedItemResponse> normalItems = normalSlice.slice.items();
        List<FeedItemResponse> hotItems = hotSlice.items();

        int normalIndex = 0;
        int hotIndex = 0;
        int normalItemsUsed = 0;
        int hotItemsUsed = 0;

        FeedItemResponse normalItem = null;
        FeedItemResponse hotItem = null;

        while(mergedItems.size() < pageSize+1 &&
                (normalIndex < normalItems.size() || hotIndex < hotItems.size())) {

            normalItem =
                    normalIndex < normalItems.size() ? normalItems.get(normalIndex) : null;

            hotItem =
                    hotIndex < hotItems.size() ? hotItems.get(hotIndex) : null;

            if(hotItem == null
                    || (normalItem != null && FEED_COMPARATOR.compare(normalItem, hotItem) <= 0 )) {

                mergedItems.add(normalItem);
                normalIndex++;
                normalItemsUsed++;
            }else{
                mergedItems.add(hotItem);
                hotIndex++;
                hotItemsUsed++;
            }
        }

        boolean hasMore = mergedItems.size() > pageSize
                || normalIndex < normalItems.size()
                || hotIndex < hotItems.size()
                || normalSlice.slice().hasMore()
                || hotSlice.hasMore();

        List<FeedItemResponse> pageItems = mergedItems.size() > pageSize ?
                                                    mergedItems.subList(0, pageSize) : mergedItems;

        String nextCursor = hasMore && !pageItems.isEmpty() ?
                FeedCursorCodec.encodeItem(pageItems.get(pageItems.size()-1)) : null;

        metricsService.recordHomeFeedMerge(
                determineMergeMode(normalSlice.slice,hotSlice),
                normalItemsUsed , hotItemsUsed
        );

        return TimelinePageResponse.builder()
                .timeLineOwnerId(userId)
                .mode(TimeLineMode.HOME_TIMELINE)
                .totalItems(totalItems)
                .feedItems(pageItems)
                .nextCursor(nextCursor)
                .build();
    }

    private String determineMergeMode(FeedSlice normalSlice, FeedSlice hotSlice) {
        boolean hasNormal = !normalSlice.items().isEmpty();
        boolean hasHot = !hotSlice.items().isEmpty();

        if(hasNormal && hasHot) {
            return "mixed merge";
        }
        if(hasNormal) {
            return "normal_only";
        }
        if(hasHot) {
            return "hot_only";
        }

        return "empty";
    }

    private FeedSlice getHotHomeFeedSlice(String userId, Set<String> hotAuthorIds,
                                          FeedCursorCodec.FeedCursor pageCursor, int pageSize) {

        if(hotAuthorIds.isEmpty()){
            return new FeedSlice(List.of() , false);
        }

        List<Post> posts = fetchHomeFeedPosts(hotAuthorIds, pageCursor, pageSize + 1);

        return buildFeedSlice(posts , pageSize , userId , hotAuthorIds);
    }

    private NormalFeedSlice getNormalHomeFeedSlice(String userId, Set<String> normalAuthorIds,
                                                   FeedCursorCodec.FeedCursor pageCursor, int pageSize) {

        if(normalAuthorIds.isEmpty()){
            var slice = new FeedSlice(List.of() , false);
            return new NormalFeedSlice(slice , "empty_normalAuthor_feed");
        }

        Optional<FeedSlice> cachedSlice = getCachedNormalHomeFeedSlice(userId , pageCursor , pageSize);

        if(cachedSlice.isPresent()){
            return new NormalFeedSlice(cachedSlice.get() , "Home page cache Hit");
        }
        
        List<Post> posts = fetchHomeFeedPosts(normalAuthorIds , pageCursor , pageSize+1);
        FeedSlice slice = buildFeedSlice(posts , pageSize , userId , normalAuthorIds);

        String nextCursor = slice.hasMore() && !slice.items.isEmpty() ?
                FeedCursorCodec.encodeItem(slice.items().get(slice.items().size()-1))
                : null;

        if(pageCursor == null && pageSize == FeedCacheService.DEFAULT_PAGE_SIZE){
            TimelinePageResponse tpResponse = new TimelinePageResponse(
                    userId,
                    TimeLineMode.HOME_TIMELINE,
                    Math.toIntExact(postRepository.countByAuthorIdIn(normalAuthorIds)),
                    slice.items(),
                    nextCursor
            );

            cacheService.cacheHomeFeed(tpResponse);
        }

        return new NormalFeedSlice(slice , "cache miss");

    }

    private FeedSlice buildFeedSlice(List<Post> posts, int pageSize, String userId,
            Set<String> visibleAuthorIds) {

        boolean hasMore = posts.size() > pageSize;
        List<Post> pagePosts = hasMore ? posts.subList(0, pageSize) : posts;

        List<FeedItemResponse> pageItems = pagePosts.stream().map(
                post -> toFeedItem(post , userId , visibleAuthorIds)
                )
                .toList();

        return new FeedSlice(pageItems , hasMore);
    }

    private FeedItemResponse toFeedItem(Post post, String viewerId, Set<String> visibleAuthorIds) {
        UserProfile author = post.getAuthor();

        double freshnessWindow = 600.0; // 10 Hours
        double timeSincePosting = Duration.between(post.getCreatedAt(), Instant.now()).toMinutes();

        double recencyScore = 1.0 - timeSincePosting/freshnessWindow;
        double hotUserPenalty = author.isHotUser() ? 0.16 : 0;

        boolean visibleAuthor = visibleAuthorIds.contains(author.getId());
        boolean isViewer = viewerId.equals(author.getId());

        double boost = visibleAuthor && isViewer ? 0.0 : 0.20 ;

        double rankingScore = Math.round((recencyScore + boost - hotUserPenalty)*100.0) / 100.0;

        String deliveryStrategy = author.isHotUser() ? "hybrid-pull" : "fan-out-on-write";
        String rankingReason = author.isHotUser() ? "hotUser bias"
                : "Recent content from a followed account";


        return FeedItemResponse.builder()
                .postId(post.getId())
                .authorId(author.getId())
                .authorHandle(author.getHandle())
                .authorName(author.getName())
                .content(post.getContent())
                .createdAt(post.getCreatedAt())
                .rankingScore(rankingScore)
                .deliveryStrategy(deliveryStrategy)
                .rankingReason(rankingReason)
                .build();
    }

    private List<Post> fetchHomeFeedPosts(Set<String> normalAuthorIds, FeedCursorCodec.FeedCursor pageCursor, int fetchSize) {
        PageRequest pageRequest = PageRequest.of(0, fetchSize);
        if(pageCursor == null){
            return postRepository.findByAuthorIdInOrderByCreatedAtDescIdDesc(normalAuthorIds , pageRequest);
        }

        return postRepository.findHomeFeedPageAfterCursor(
                normalAuthorIds, pageCursor.createdAt() , pageCursor.postId() , pageRequest
        );
    }

    private Optional<FeedSlice> getCachedNormalHomeFeedSlice(String userId,
                                                             FeedCursorCodec.FeedCursor pageCursor, int pageSize) {
        if(pageCursor != null){
            metricsService.recordHomeFeedCacheLookup("bypass_cursor");
            return Optional.empty();
        }

        if(pageSize > FeedCacheService.DEFAULT_PAGE_SIZE){
            metricsService.recordHomeFeedCacheLookup("bypass_page_size");
            return Optional.empty();
        }

        Optional<TimelinePageResponse> cachedPage = cacheService.getHomeFeed(userId);
        if(cachedPage.isPresent()){
            Optional<FeedSlice> converted = convertCachedHomePage(cachedPage.get() , pageSize);
            metricsService.recordHomeFeedCacheLookup(converted.isPresent() ? "hit" : "incomplete");
            return converted;
        }else{
            metricsService.recordHomeFeedCacheLookup("cache miss");
            return Optional.empty();
        }
    }

    private Optional<FeedSlice> convertCachedHomePage(TimelinePageResponse cachedHomePage, int pageSize) {
        if(cachedHomePage.feedItems().size() < pageSize && cachedHomePage.nextCursor() != null){
            return Optional.empty();
        }
        List<FeedItemResponse> pageItems = cachedHomePage.feedItems().stream().limit(pageSize)
                .toList();

        FeedSlice slice = new FeedSlice(pageItems , cachedHomePage.totalItems() > pageItems.size());
        return Optional.of(slice);
    }

    private VisibleAuthors getVisibleAuthors(UserProfile viewer) {
        List<FollowRelation> followRelations = followRelationRepository.findByFollowerId(viewer.getId());

        Set<String> allAuthorIds = new LinkedHashSet<>();
        Set<String> hotAuthorIds = new LinkedHashSet<>();
        Set<String> normalAuthorIds = new LinkedHashSet<>();

        allAuthorIds.add(viewer.getId());
        if(viewer.isHotUser()){
            hotAuthorIds.add(viewer.getId());
        }else{
            normalAuthorIds.add(viewer.getId());
        }


        //Potenial N+1 solved by explicit Join FETCH JPQL
        for(FollowRelation followRelation : followRelations){
            UserProfile author = followRelation.getTargetUser();

            allAuthorIds.add(author.getId());
            if(author.isHotUser()){
                hotAuthorIds.add(author.getId());
            }else{
                normalAuthorIds.add(author.getId());
            }
        }

        return new VisibleAuthors(allAuthorIds, hotAuthorIds, normalAuthorIds);
    }

    private int normalizedLimit(int limit) {
        if(limit <= 0){
            return FeedCacheService.DEFAULT_PAGE_SIZE;
        }
        return Math.min(limit, 20);
    }

    private record IdempotencyPostAttempt(Optional<PostCreationRequest> requestRecord ,
                                          Optional<PostResponse> replayedResponse , boolean isProgress){}
    private record VisibleAuthors(Set<String> allAuthorIds , Set<String> hotAuthorIds , Set<String> normalAuthorIds){ }
    private record FeedSlice(List<FeedItemResponse> items , boolean hasMore){}
    private record NormalFeedSlice(FeedSlice slice , String cacheOutcome){}
}
