package com.rms.config;

import com.rms.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Periodically transitions published vacancies whose application deadline has passed
 * into the EXPIRED status. Retrieval methods also synchronize expiration on read so
 * results are always up to date even between scheduled runs.
 */
@Component
@RequiredArgsConstructor
public class JobExpirationScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobExpirationScheduler.class);

    private final JobRepository jobRepository;

    @Scheduled(fixedDelayString = "${rms.jobs.expiration-check-ms:900000}")
    @Transactional
    public void expirePastDeadlineVacancies() {
        int updated = jobRepository.expirePastDeadlineJobs(LocalDate.now());
        if (updated > 0) {
            log.info("Marked {} past-deadline job vacancy(ies) as EXPIRED", updated);
        }
    }
}
