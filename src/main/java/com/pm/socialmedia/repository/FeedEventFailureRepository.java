package com.pm.socialmedia.repository;

import com.pm.socialmedia.models.FeedEventFailure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FeedEventFailureRepository extends JpaRepository<FeedEventFailure, String> {
}
