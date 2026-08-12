package com.pm.socialmedia.repository;

import com.pm.socialmedia.models.Post;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;

@Repository
public interface PostRepository extends JpaRepository<Post, String> {
    @EntityGraph(attributePaths = "author")
    List<Post> findByAuthorIdInOrderByCreatedAtDescIdDesc(Collection<String> authorIds , Pageable pageable);

    @EntityGraph(attributePaths = "author")
    List<Post> findByAuthorIdOrderByCreatedAtDescIdDesc(String authorId , Pageable pageable);

    @EntityGraph(attributePaths = "author")
    @Query("""
        select p from Post p
            where p.author.id in :authorIds
                and (p.createdAt < :createdAt
                    or (p.createdAt = :createdAt and p.id < :postId))
                        order by p.createdAt desc, p.id desc
    """)
    List<Post> findHomeFeedPageAfterCursor(
            @Param("authorIds")     Collection<String> normalAuthorIds,
            @Param("createdAt")     Instant instant,
            @Param("postId")        String postId,
            Pageable pageable
    );



    @EntityGraph(attributePaths = "author")
    @Query("""
        select p from Post p
            where p.author.id = :authorId
                and (p.createdAt < :createdAt
                    or (p.createdAt = :createdAt and p.id < :postId))
                        order by p.createdAt desc, p.id desc
    """)
    List<Post> findUserFeedPageAfterCursor(
            @Param("authorId") String authorId,
            @Param("createdAt") Instant createdAt,
            @Param("postId") String postId,
            Pageable pageable);

    long countByAuthorIdIn(Collection<String> authorIds);

    long countByAuthorId(String userId);
}
