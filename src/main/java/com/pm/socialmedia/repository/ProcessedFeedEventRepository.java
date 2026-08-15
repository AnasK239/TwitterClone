package com.pm.socialmedia.repository;

import com.pm.socialmedia.models.ProcessedFeedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProcessedFeedEventRepository extends JpaRepository<ProcessedFeedEvent, String> {
}
