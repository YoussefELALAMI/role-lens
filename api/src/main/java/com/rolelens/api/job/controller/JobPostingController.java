package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.CreatePostingRequest;
import com.rolelens.api.job.dto.PostingDetails;
import com.rolelens.api.job.dto.PostingResponse;
import com.rolelens.api.job.service.JobPostingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
            @Valid @RequestBody CreatePostingRequest request
    ){
        JobPostingService.SavedPosting saved = service.create(request);

        return ResponseEntity
                .status(saved.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(saved.posting());
    }

    @GetMapping
    public List<PostingResponse> findAll() {
        return service.findAll();
    }
}
