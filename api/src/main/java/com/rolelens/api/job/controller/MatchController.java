package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.MatchDetails;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.service.MatchService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/postings/{postingId}/match")
public class MatchController {

    private final MatchService service;

    public MatchController(MatchService service) {
        this.service = service;
    }

    /** Compares the ad with the current CV. 201 for a new report, 200 when nothing changed since the last one. */
    @PostMapping
    public ResponseEntity<MatchDetails> match(@RequestAttribute Visitor visitor, @PathVariable UUID postingId) {
        MatchService.SavedMatch saved = service.match(visitor, postingId);

        return ResponseEntity
                .status(saved.isNew() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(saved.match());
    }
}
