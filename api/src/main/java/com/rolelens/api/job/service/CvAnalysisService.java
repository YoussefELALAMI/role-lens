package com.rolelens.api.job.service;

import com.rolelens.api.job.dto.CvAnalysisResult;
import com.rolelens.api.job.dto.CvProfile;
import com.rolelens.api.job.entity.CvProfileEntity;
import com.rolelens.api.job.exception.ModelProcessingException;
import com.rolelens.api.job.repository.CvProfileRepository;
import com.rolelens.api.job.utilities.CvText;
import com.rolelens.api.job.utilities.ExperienceMonths;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads a CV with the model. Today: the structured profile (M1-2): extract, ground, save.
 * The ATS view and findings (M1-1) are not produced here yet and stay null.
 */
@Service
public class CvAnalysisService {

    private final ProfileExtractor extractor;
    private final CvProfileRepository profileRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public CvAnalysisService(ProfileExtractor extractor, CvProfileRepository profileRepository,
                             ObjectMapper objectMapper) {
        this(extractor, profileRepository, objectMapper, Clock.systemDefaultZone());
    }

    /** For tests: a fixed clock makes experience_months and created_at predictable. */
    CvAnalysisService(ProfileExtractor extractor, CvProfileRepository profileRepository,
                      ObjectMapper objectMapper, Clock clock) {
        this.extractor = extractor;
        this.profileRepository = profileRepository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /**
     * Has the CV read, checks its skills, and saves the result as the CV's cv_profile row, replacing any
     * earlier one.
     *
     * @throws ModelProcessingException when the model gives no valid answer; nothing is saved then
     */
    CvAnalysisResult analyze(UUID cvId, String rawText) throws ModelProcessingException {
        CvProfile profile = ProfileGrounding.ground(extractor.extract(rawText), CvText.of(rawText)).profile();

        JsonNode json = objectMapper.valueToTree(profile);
        int experienceMonths = ExperienceMonths.total(profile.experience(), YearMonth.now(clock));

        CvProfileEntity row = profileRepository.findById(cvId).orElseGet(() -> new CvProfileEntity(cvId));
        row.replace(json, experienceMonths, extractor.promptVersion(), CvProfile.SCHEMA_VERSION,
                OffsetDateTime.now(clock));
        profileRepository.save(row);

        return new CvAnalysisResult(null, null, json);
    }

    /** The last reading of this CV, or empty when the model never gave a valid one. */
    Optional<CvProfileEntity> lastReadingOf(UUID cvId) {
        return profileRepository.findById(cvId)
                .filter(row -> CvProfile.SCHEMA_VERSION.equals(row.getSchemaVersion()));
    }

    /** Whether the CV was read with an earlier prompt than the current one. */
    boolean isOutdated(CvProfileEntity reading) {
        return !extractor.promptVersion().equals(reading.getPromptVersion());
    }
}
