package com.pm.socialmedia.services.impl;

import com.pm.socialmedia.dto.FeedItemResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.regex.Pattern;

public class FeedCursorCodec {
    private static final String SEPARATOR = "|";
    private static final String SEPARATOR_REGEX = Pattern.quote(SEPARATOR);

    private FeedCursorCodec() {}

     static FeedCursor parseCursor(String cursor) {
        if(cursor == null || cursor.isBlank()) {
            return null;
        }
        String[] split = cursor.split(SEPARATOR_REGEX,2);
        if(split.length != 2 || split[0].isBlank() || split[1].isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor");
        }

        try {
            long epochMs = Long.parseLong(split[0]);
            return new FeedCursor(Instant.ofEpochMilli(epochMs) , split[1]);
        }catch(RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor");
        }
    }

    static String encodeItem(FeedItemResponse item){
        return encodeItem(item.createdAt() , item.postId());
    }

    static String encodeItem(Instant createdAt, String postId) {
        return createdAt.toEpochMilli() + SEPARATOR + postId;
    }

    record FeedCursor(Instant createdAt , String postId){

    }
}
