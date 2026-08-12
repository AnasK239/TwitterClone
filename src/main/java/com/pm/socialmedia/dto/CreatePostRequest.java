package com.pm.socialmedia.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder
public record CreatePostRequest(
        @NotBlank String idempotencyKey,
        @NotBlank String authorId,
        @NotBlank @Size(max = 300) String content
) {
}
