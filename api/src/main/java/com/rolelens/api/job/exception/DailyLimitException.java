package com.rolelens.api.job.exception;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

/** A daily limit is reached. The answer also has a Retry-After header, which says when to come back. */
public class DailyLimitException extends ResponseStatusException {

    private final HttpHeaders headers = new HttpHeaders();

    public DailyLimitException(HttpStatus status, String message, Duration untilTomorrow) {
        super(status, message);
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(untilTomorrow.toSeconds()));
    }

    @Override
    public HttpHeaders getHeaders() {
        return headers;
    }
}
