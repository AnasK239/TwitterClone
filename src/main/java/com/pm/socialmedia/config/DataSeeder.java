package com.pm.socialmedia.config;

import com.pm.socialmedia.models.FollowRelation;
import com.pm.socialmedia.models.Post;
import com.pm.socialmedia.models.UserProfile;
import com.pm.socialmedia.repository.FollowRelationRepository;
import com.pm.socialmedia.repository.PostRepository;
import com.pm.socialmedia.repository.UserProfileRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

@Configuration
public class DataSeeder {

    @Bean
     CommandLineRunner seedData(
            UserProfileRepository userProfileRepository,
            FollowRelationRepository followRelationRepository,
            PostRepository postRepository
    ) {
        return ignored -> {
            if(userProfileRepository.count() > 0L){
                return;
            }

            UserProfile Anas = new UserProfile("u1" , "Anas" , "Anas" , "CSE" , false);
            UserProfile Ahmed = new UserProfile("u2" , "Ahmed" , "Ahmed" , "CSE Aswell" , true);
            UserProfile Basel = new UserProfile("u3" , "Basel" , "Basel" , "CSE Might Aswell" , false);
            UserProfile Tico = new UserProfile("u4" , "Tico" , "Tico" , "ECE Unfortunately" , true);

            List<UserProfile> userProfiles = List.of(Anas, Ahmed, Basel, Tico);

            userProfileRepository.saveAll(userProfiles);

            followRelationRepository.saveAll(List.of(
                    new FollowRelation(Anas , Ahmed),
                    new FollowRelation(Anas , Basel),
                    new FollowRelation(Anas , Tico),
                    new FollowRelation(Basel , Tico),
                    new FollowRelation(Basel , Ahmed),
                    new FollowRelation(Ahmed , Basel),
                    new FollowRelation(Ahmed , Tico),
                    new FollowRelation(Tico , Basel),
                    new FollowRelation(Tico , Ahmed)
                )
            );

            postRepository.saveAll(
                    Stream.of(
                            new Post(UUID.randomUUID().toString() , Basel , "My name is Basel this is my first post , iam a normal user"),
                            new Post(UUID.randomUUID().toString() , Ahmed , "My name is Ahmed this is my first post , iam a hot user"),
                            new Post(UUID.randomUUID().toString() , Tico , "My name is Tico this is my first post , iam a hot user"),
                            new Post(UUID.randomUUID().toString() , Anas , "My name is Anas this is my first post , i own this platform but iam a normal user anyways"),
                            new Post(UUID.randomUUID().toString() , Anas , "This was a cool project"),
                            new Post(UUID.randomUUID().toString() , Ahmed , "Having a great time being a hot user")
                    ).toList()
            );


        };
    }
}
