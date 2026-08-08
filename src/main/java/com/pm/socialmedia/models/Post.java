package com.pm.socialmedia.models;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;


@Entity
@Table(name = "posts")
@Getter
@NoArgsConstructor
public class Post {
    @Id
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id" , nullable = false)
    private UserProfile author;

    @Setter
    @Column(nullable = false , length = 200)
    private String content;

    @Column(nullable = false , updatable = false)
    private Instant createdAt;

    public Post(String id, UserProfile author, String content) {
        this.id = id;
        this.author = author;
        this.content = content;
    }

    @PrePersist
    void onCreate() {
        if(createdAt == null) {
            createdAt = Instant.now();
        }
    }

}
