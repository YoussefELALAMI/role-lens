package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.CreatePostingRequest;
import com.rolelens.api.job.dto.PostingDetails;
import com.rolelens.api.job.dto.PostingResponse;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.service.JobPostingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/postings")
public class JobPostingController {

    private final JobPostingService service;

    public JobPostingController(JobPostingService service) {
        this.service = service;
    }

    /** 201 for a new ad, 200 when the same ad was already saved. */
    @PostMapping
    public ResponseEntity<PostingDetails> create(
            @RequestAttribute Visitor visitor,
            @Valid @RequestBody CreatePostingRequest request
    ){
        JobPostingService.SavedPosting saved = service.create(visitor, request);

        return ResponseEntity
                .status(saved.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(saved.posting());
    }

    @GetMapping
    public List<PostingResponse> findAll(@RequestAttribute Visitor visitor) {
        return service.findAll(visitor);
    }

    @GetMapping("/{postingId}")
    public PostingDetails find(@RequestAttribute Visitor visitor, @PathVariable UUID postingId) {
        return service.find(visitor, postingId);
    }

    @DeleteMapping("/{postingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestAttribute Visitor visitor, @PathVariable UUID postingId) {
        service.delete(visitor, postingId);
    }
}
