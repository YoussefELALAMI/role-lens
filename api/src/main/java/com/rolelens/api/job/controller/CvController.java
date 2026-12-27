package com.rolelens.api.job.controller;

import com.rolelens.api.job.dto.CvDetails;
import com.rolelens.api.job.service.CvService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;

@RestController
@RequestMapping("/api/cv")
public class CvController {

    private final CvService service;

    public CvController(CvService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CvDetails> uploadCv(
            @RequestParam("file") MultipartFile file
            ) {
        CvDetails response = service.uploadCV(file);

        return ResponseEntity
                .created(URI.create("/api/cv/" + response.id()))
                .body(response);
    }

    /** The last CV uploaded. 204 when there is none yet: nothing is wrong on a first visit. */
    @GetMapping("/current")
    public ResponseEntity<CvDetails> current() {
        return service.current()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
