package com.pm.socialmedia.repository;

import com.pm.socialmedia.models.DeadLetterFeedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DeadLetterFeedEventRepository extends JpaRepository<DeadLetterFeedEvent, String> {
}
