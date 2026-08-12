package com.pm.socialmedia.repository;

import com.pm.socialmedia.models.PostCreationRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PostCreationRequestRepository extends JpaRepository<PostCreationRequest, Long> {

    Optional<PostCreationRequest> findByUserIdAndIdempotencyKey(String authorId, String idempotencyKey);

}
