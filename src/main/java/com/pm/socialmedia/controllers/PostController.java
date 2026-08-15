package com.pm.socialmedia.controllers;

import com.pm.socialmedia.dto.CreatePostRequest;
import com.pm.socialmedia.dto.PostResponse;
import com.pm.socialmedia.services.FeedService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/posts")
public class PostController {
    private final FeedService feedService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PostResponse createPost(
            @Valid @RequestBody CreatePostRequest request
    ){
        return feedService.createPost(request.authorId() , request.content() , request.idempotencyKey());
    }

    @GetMapping("/{postId}")
    public PostResponse getPost(
            @PathVariable String postId
    ){
        return feedService.getPost(postId);
    }

}
