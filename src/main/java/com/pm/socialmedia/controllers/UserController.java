package com.pm.socialmedia.controllers;

import com.pm.socialmedia.dto.UserProfileResponse;
import com.pm.socialmedia.services.FeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
public class UserController {
    private final FeedService feedService;


    @GetMapping()
    public List<UserProfileResponse> getUsers(){
        return feedService.getUsers();
    }
}
