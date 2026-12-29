package com.rolelens.api.job.service;


import com.rolelens.api.job.dto.CvAnalysisResult;
import com.rolelens.api.job.dto.CvDetails;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.entity.Cv;
import com.rolelens.api.job.entity.CvProfileEntity;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.utilities.ControlCharacters;
import com.rolelens.api.job.utilities.CvTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import tools.jackson.databind.node.JsonNodeFactory;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class CvService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final int MAX_PAGES = 100;

    /**
     * About fifteen full pages. The whole text goes to the model, up to four more times for each report: without
     * a limit, one PDF could cost as much as hundreds of CVs.
     */
    static final int MAX_TEXT_LENGTH = 50_000;

    /**
     * How many files are in the memory at the same moment. The next ones wait on the disk. Without it, and with 512 MB,
     * 44 of 80 files of 5 MB sent at once failed.
     */
    static final int FILES_AT_ONCE = 3;

    private static final Duration LONGEST_WAIT = Duration.ofSeconds(30);

    private final CvRepository cvRepository;
    private final CvAnalysisService analysisService;
    private final DailyLimit dailyLimit;
    private final Duration longestWait;
    private final Semaphore turns = new Semaphore(FILES_AT_ONCE, true);

    @Autowired
    public CvService(
            CvRepository cvRepository,
            CvAnalysisService analysisService,
            DailyLimit dailyLimit
    ) {
        this(cvRepository, analysisService, dailyLimit, LONGEST_WAIT);
    }

    /** For tests: choose how long a file waits for its turn. */
    CvService(
            CvRepository cvRepository,
            CvAnalysisService analysisService,
            DailyLimit dailyLimit,
            Duration longestWait
    ) {
        this.cvRepository = cvRepository;
        this.analysisService = analysisService;
        this.dailyLimit = dailyLimit;
        this.longestWait = longestWait;
    }

    /** The last CV of this visitor, the one that their job ads are compared with. Empty before the first upload. */
    public Optional<CvDetails> current(Visitor visitor) {
        return cvRepository.findFirstByVisitorOrderByUploadedAtDesc(visitor.id())
                .map(cv -> details(cv, null));
    }

    public CvDetails uploadCV(Visitor visitor, MultipartFile file) {
        validateFile(file);

        String fileName = safeFileName(file.getOriginalFilename());
        ExtractedCv extracted = extract(file);

        // The file is good, and the model reads it at each upload.
        dailyLimit.takeOne(visitor);

        Cv cv = cvRepository.findByVisitorAndFileSha256(visitor.id(), extracted.sha256()).orElse(null);

        if (cv == null) {
            cv = new Cv(visitor.id(), fileName, extracted.sha256(), extracted.pageCount(), extracted.rawText());
        } else {
            // Same PDF: it keeps its row, and the match reports that go with it.
            cv.uploadAgain(fileName, extracted.rawText());
        }

        cv = cvRepository.save(cv);

        // Always retry analysis on upload, including repeated uploads.
        JsonNode atsView = null;

        try {
            CvAnalysisResult result =
                    analysisService.analyze(cv.getId(), cv.getRawText());

            if (result == null) {
                throw new ModelProcessingException(
                        "Model returned no result");
            }

            cv.updateFindings(result.atsFindings() != null
                    ? result.atsFindings()
                    : JsonNodeFactory.instance.arrayNode());
            cv = cvRepository.save(cv);
            atsView = result.atsView();

        } catch (ModelProcessingException e) {
            // The CV is saved, and its last reading is kept if it has one.
        }

        return details(cv, atsView);
    }

    /** Everything that needs the file itself. The memory has forgotten it before the model reads the text, which is slower. */
    private ExtractedCv extract(MultipartFile file) {
        waitForATurn();

        // In small pieces. With file.getBytes(), each thread keeps a copy of its last file outside the limit of Java.
        try (InputStream pieces = new BufferedInputStream(file.getInputStream())) {
            byte[] pdfBytes = pieces.readAllBytes();
            validatePdfSignature(pdfBytes);
            return extractText(pdfBytes);
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Could not read uploaded file"
            );
        } finally {
            turns.release();
        }
    }

    private void waitForATurn() {
        try {
            if (turns.tryAcquire(longestWait.toMillis(), TimeUnit.MILLISECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "RoleLens is reading many CVs right now. Try again in a minute."
        );
    }

    /** The same answer for an upload and for a later visit. */
    private CvDetails details(Cv cv, JsonNode atsView) {
        CvProfileEntity reading = analysisService.lastReadingOf(cv.getId()).orElse(null);

        return new CvDetails(
                cv.getId(),
                cv.getFileName(),
                cv.getRawText(),
                atsView,
                cv.getAtsFindings(),
                reading == null ? null : reading.getProfile(),
                reading != null && analysisService.isOutdated(reading)
        );
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A PDF file is required");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "File must not exceed 5 MB");
        }

        if (!"application/pdf".equalsIgnoreCase(
                file.getContentType())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only PDF files are accepted");
        }
    }

    private void validatePdfSignature(byte[] bytes) {
        byte[] signature = {'%', 'P', 'D', 'F', '-'};

        if (bytes.length < signature.length) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid PDF file");
        }

        for (int i = 0; i < signature.length; i++) {
            if (bytes[i] != signature[i]) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Invalid PDF file");
            }
        }
    }

    private byte[] calculateSha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "SHA-256 is unavailable", e);
        }
    }

    private String safeFileName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "uploaded-cv.pdf";
        }

        String normalized = originalName.replace('\\', '/');
        String name = normalized.substring(
                normalized.lastIndexOf('/') + 1);

        return name.isBlank() ? "uploaded-cv.pdf" : name;
    }

    private ExtractedCv extractText(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            int pageCount = document.getNumberOfPages();

            if (pageCount < 1 || pageCount > MAX_PAGES) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "PDF must contain between 1 and "
                                + MAX_PAGES + " pages");
            }

            String rawText = ControlCharacters.remove(
                    new CvTextStripper(MAX_TEXT_LENGTH).getText(document));

            if (rawText == null || rawText.isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "PDF contains no extractable text");
            }

            return new ExtractedCv(calculateSha256(bytes), rawText, pageCount);

        } catch (CvTextStripper.TooMuchTextException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PDF contains too much text");
        } catch (org.apache.pdfbox.pdmodel.encryption
                         .InvalidPasswordException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password-protected PDFs are not supported");
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Could not parse PDF");
        }
    }

    private record ExtractedCv(byte[] sha256, String rawText, int pageCount) {}
}
