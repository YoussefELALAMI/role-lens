package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.dto.ExtractedPosting;
import com.rolelens.api.job.dto.ExtractedPosting.Requirement;
import com.rolelens.api.job.dto.MatchDetails;
import com.rolelens.api.job.dto.MatchReading;
import com.rolelens.api.job.dto.MatchReading.Answer;
import com.rolelens.api.job.dto.MatchResult;
import com.rolelens.api.job.dto.Visitor;
import com.rolelens.api.job.entity.Cv;
import com.rolelens.api.job.entity.JobPosting;
import com.rolelens.api.job.entity.MatchReport;
import com.rolelens.api.job.enums.ExtractionStatus;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.job.repository.MatchReportRepository;
import com.rolelens.api.job.utilities.ContentHasher;
import com.rolelens.api.job.utilities.CvText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Compares a saved job ad with the current CV: read, ground, save. */
@Service
public class MatchService {

    private static final Logger log = LoggerFactory.getLogger(MatchService.class);

    static final String POSTING_NOT_READ =
            "This job ad hasn't been read yet. Save it again, then compare it with your CV.";
    static final String NO_CV = "Upload your CV first: the job ad is compared with it.";
    static final String MODEL_DOWN = "Your CV and this job ad could not be compared this time. Try again in a minute.";

    private final JobPostingRepository postings;
    private final CvRepository cvs;
    private final CvProfileRepository profiles;
    private final MatchReportRepository reports;
    private final Matcher matcher;
    private final DailyLimit dailyLimit;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public MatchService(JobPostingRepository postings, CvRepository cvs, CvProfileRepository profiles,
                        MatchReportRepository reports, Matcher matcher, DailyLimit dailyLimit,
                        ObjectMapper objectMapper) {
        this(postings, cvs, profiles, reports, matcher, dailyLimit, objectMapper, Clock.systemDefaultZone());
    }

    /** For tests: a fixed clock makes the months of a job still going on predictable. */
    MatchService(JobPostingRepository postings, CvRepository cvs, CvProfileRepository profiles,
                 MatchReportRepository reports, Matcher matcher, DailyLimit dailyLimit, ObjectMapper objectMapper,
                 Clock clock) {
        this.postings = postings;
        this.cvs = cvs;
        this.profiles = profiles;
        this.reports = reports;
        this.matcher = matcher;
        this.dailyLimit = dailyLimit;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** The report, and whether this request is the one that made it. */
    public record SavedMatch(MatchDetails match, boolean isNew) {
    }

    /**
     * Compares an ad with the last CV of the same visitor. As long as neither of them changes, nor the prompt,
     * nor the rules, nor the month, the same report comes back without asking the model again.
     * <p>
     * Not transactional on purpose: the model can take a minute, and a database connection must not
     * be held for that long.
     *
     * @throws ResponseStatusException 404 when the ad isn't saved, 409 when the ad hasn't been read or
     *                                 there is no CV, 503 when the model fails, 429 or 503 when a daily
     *                                 limit is reached, each with a sentence for the user
     */
    public SavedMatch match(Visitor visitor, UUID postingId) {
        JobPosting posting = postings.findByVisitorAndId(visitor.id(), postingId)
                .orElseThrow(MatchService::unknownPosting);
        if (posting.getExtractionStatus() != ExtractionStatus.DONE
                || !ExtractedPosting.SCHEMA_VERSION.equals(posting.getSchemaVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, POSTING_NOT_READ);
        }
        Cv cv = cvs.findFirstByVisitorOrderByUploadedAtDesc(visitor.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, NO_CV));
        // Null when the model could not read the CV: the years and the languages are then left to check.
        CvProfile profile = profiles.findById(cv.getId())
                .filter(row -> CvProfile.SCHEMA_VERSION.equals(row.getSchemaVersion()))
                .map(row -> objectMapper.treeToValue(row.getProfile(), CvProfile.class))
                .orElse(null);
        YearMonth currentMonth = YearMonth.now(clock);

        byte[] inputHash = hashOf(posting, cv, profile, currentMonth);
        Optional<MatchReport> existing = reports.findByInputHash(inputHash);
        if (existing.isPresent()) {
            return new SavedMatch(MatchDetails.from(existing.get()), false);
        }

        ExtractedPosting extracted = objectMapper.treeToValue(posting.getExtracted(), ExtractedPosting.class);
        CvText cvText = CvText.of(cv.getRawText());
        List<Requirement> toAsk = MatchGrounding.toAsk(extracted, cvText, profile);
        List<Requirement> jobsToAsk = MatchGrounding.jobsToAsk(extracted, cvText, profile);
        if (!toAsk.isEmpty() || !jobsToAsk.isEmpty()) {
            dailyLimit.takeOne(visitor);
        }
        MatchReading reading = read(posting, toAsk, jobsToAsk, cvText);
        MatchGrounding.Result result = MatchGrounding.ground(extracted, reading, cvText, profile, currentMonth);

        return save(visitor, new MatchReport(posting.getId(), cv.getId(), inputHash, result.match().fitScore(),
                result.unverified(), objectMapper.valueToTree(result.match()), matcher.model(),
                matcher.promptVersion(), MatchResult.SCHEMA_VERSION, OffsetDateTime.now(clock)));
    }

    /** What the model says about the requirements, then about the jobs. It is only asked what is left to ask. */
    private MatchReading read(JobPosting posting, List<Requirement> requirements, List<Requirement> jobs, CvText cv) {
        List<Answer> answers = new ArrayList<>();
        try {
            if (!requirements.isEmpty()) {
                answers.addAll(matcher.match(posting.getTitle(), requirements, cv).requirements());
            }
            if (!jobs.isEmpty()) {
                answers.addAll(matcher.compareJobs(posting.getTitle(), jobs, cv).requirements());
            }
        } catch (ModelProcessingException e) {
            log.warn("Posting {} could not be compared: {}", posting.getId(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, MODEL_DOWN);
        }
        return new MatchReading(answers);
    }

    private SavedMatch save(Visitor visitor, MatchReport report) {
        try {
            return new SavedMatch(MatchDetails.from(reports.save(report)), true);
        } catch (DataIntegrityViolationException e) {
            // Another request made the same comparison a moment ago: use its report.
            Optional<MatchReport> theirs = reports.findByInputHash(report.getInputHash());
            if (theirs.isEmpty() && !postings.existsByVisitorAndId(visitor.id(), report.getPostingId())) {
                // The user deleted the ad while it was being compared.
                throw unknownPosting();
            }
            return new SavedMatch(MatchDetails.from(theirs.orElseThrow(() -> e)), false);
        }
    }

    private static ResponseStatusException unknownPosting() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, JobPostingService.UNKNOWN_POSTING);
    }

    /**
     * Everything the report depends on. The skills of the profile aren't there, because the match looks for
     * them in the text itself. The month is there for the jobs still going on. The two ids belong to one
     * visitor, so a report can never be found by another one.
     */
    private byte[] hashOf(JobPosting posting, Cv cv, CvProfile profile, YearMonth currentMonth) {
        return ContentHasher.sha256(String.join("\n",
                posting.getId().toString(), posting.getExtracted().toString(),
                cv.getId().toString(), cv.getRawText(),
                profile == null ? "not read" : profile.experience() + "\n" + profile.languages(),
                matcher.model(), matcher.promptVersion(), MatchResult.SCHEMA_VERSION,
                currentMonth.toString())).getBytes();
    }
}
