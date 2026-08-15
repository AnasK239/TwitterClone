package com.pm.socialmedia.services.impl;

import com.pm.socialmedia.models.OutboxEvent;
import com.pm.socialmedia.models.Post;
import com.pm.socialmedia.repository.OutboxEventRepository;
import com.pm.socialmedia.services.FeedEventOutboxService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class FeedEventOutboxServiceImpl implements FeedEventOutboxService {

    private final OutboxEventRepository outboxEventRepository;

    @Override
    public void enqueuePostCreated(Post post) {
        outboxEventRepository.save(new OutboxEvent(post));
    }
}
