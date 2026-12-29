package com.rolelens.api.job.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Every error leaves the API as {"message": "..."}, which is what the web app shows. Spring's own
 * errors (bad JSON, wrong method, wrong content type, file too big) keep their 4xx status thanks to
 * the parent class; anything unexpected is a 500 that says nothing about the inside.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    public record ApiError(String message) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> handleResponseStatus(
            ResponseStatusException exception) {

        HttpStatus status = HttpStatus.valueOf(
                exception.getStatusCode().value()
        );

        return ResponseEntity
                .status(status)
                .headers(exception.getHeaders()) // Retry-After, when a limit is reached
                .body(new ApiError(exception.getReason()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(
            Exception exception) {

        // The type and our own frames only: a message can quote a CV or an ad.
        log.error("Unexpected {} at {}", exception.getClass().getName(),
                Arrays.stream(exception.getStackTrace())
                        .filter(frame -> frame.getClassName().startsWith("com.rolelens."))
                        .limit(5)
                        .toList());

        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError("An unexpected error occurred"));
    }

    /** The messages written on the request's fields, such as "Paste the text of the job ad." */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {

        String message = exception.getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .sorted()
                .collect(Collectors.joining(" "));

        return new ResponseEntity<>(new ApiError(message), headers, status);
    }

    /** Spring describes its errors in a ProblemDetail: keep the status and headers, send our shape. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        String message = body instanceof ProblemDetail problem && problem.getDetail() != null
                ? problem.getDetail()
                : "The request could not be handled";

        return new ResponseEntity<>(new ApiError(message), headers, status);
    }
}
