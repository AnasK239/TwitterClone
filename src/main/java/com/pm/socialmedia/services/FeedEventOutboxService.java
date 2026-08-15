package com.pm.socialmedia.services;

import com.pm.socialmedia.models.Post;

public interface FeedEventOutboxService {
    void enqueuePostCreated(Post post);
}
