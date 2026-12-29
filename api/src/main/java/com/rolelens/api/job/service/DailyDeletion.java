package com.rolelens.api.job.service;

import com.rolelens.api.job.repository.CvRepository;
import com.rolelens.api.job.repository.JobPostingRepository;
import com.rolelens.api.job.repository.ModelUsageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

/**
 * Online, deletes the ads and the CVs a day after they were given. The profile of a CV and the match reports go
 * with them, in the database. On your own computer this class isn't there: nothing is deleted by itself.
 */
@Component
@EnableScheduling
@Profile("online")
class DailyDeletion {

    private static final Logger log = LoggerFactory.getLogger(DailyDeletion.class);

    /** Not a setting: the page promises a day, and a setting could make it lie. */
    private static final Duration KEPT_FOR = Duration.ofDays(1);

    private final JobPostingRepository postings;
    private final CvRepository cvs;
    private final ModelUsageRepository usage;

    DailyDeletion(JobPostingRepository postings, CvRepository cvs, ModelUsageRepository usage) {
        this.postings = postings;
        this.cvs = cvs;
        this.usage = usage;
    }

    /** Runs as soon as the application starts too: it may have been stopped when the time came. */
    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
    void deleteWhatIsTooOld() {
        OffsetDateTime aDayAgo = OffsetDateTime.now().minus(KEPT_FOR);
        int deletedAds = postings.deleteSavedBefore(aDayAgo);
        int deletedCvs = cvs.deleteUploadedBefore(aDayAgo);
        usage.deleteBefore(LocalDate.now(ZoneOffset.UTC));

        if (deletedAds + deletedCvs > 0) {
            log.info("Deleted after a day: {} ads and {} CVs", deletedAds, deletedCvs);
        }
    }
}
