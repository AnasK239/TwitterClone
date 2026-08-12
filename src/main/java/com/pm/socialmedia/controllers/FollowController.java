package com.pm.socialmedia.controllers;

import com.pm.socialmedia.dto.FollowResponse;
import com.pm.socialmedia.dto.FollowingResponse;
import com.pm.socialmedia.services.FeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/follows")
@RequiredArgsConstructor
public class FollowController {
    private final FeedService feedService;


    @GetMapping
    public FollowingResponse getFollowing(
            @RequestParam String followerId
    ){
        return feedService.getFollowing(followerId);
    }

    @PostMapping("/{userId}")
    public FollowResponse followUser(
            @PathVariable String userId,
            @RequestParam String followerId
    ){
        return feedService.follow(followerId , userId);
    }

    @DeleteMapping("/{userId}")
    public FollowResponse unfollowUser(
            @PathVariable String userId,
            @RequestParam String followerId
    ){
        return feedService.unfollow(followerId , userId);
    }
}
