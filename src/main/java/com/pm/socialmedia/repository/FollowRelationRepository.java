package com.pm.socialmedia.repository;

import com.pm.socialmedia.models.FollowRelation;
import com.pm.socialmedia.models.FollowRelationId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

import java.util.List;

@Repository
public interface FollowRelationRepository extends JpaRepository<FollowRelation, FollowRelationId> {

    @Query("""
    select fr from FollowRelation fr
    join fetch fr.targetUser
    where fr.id.followerId = :followerId
    """)
    List<FollowRelation> findByFollowerId(String followerId);

    List<FollowRelation> findByTargetUserId(String targetUserId);

    long countByFollowerId(String followerId);
}
