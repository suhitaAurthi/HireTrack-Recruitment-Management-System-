package com.rms.service.impl;

import com.rms.dto.AnalyticsDashboardDto;
import com.rms.dto.JobApplicationCountDto;
import com.rms.entity.ApplicationStatus;
import com.rms.entity.InterviewStatus;
import com.rms.entity.Job;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.InterviewRepository;
import com.rms.repository.JobRepository;
import com.rms.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes recruitment analytics metrics strictly via JPA repositories so
 * controllers remain thin and free of database or aggregation logic.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsServiceImpl implements AnalyticsService {

    private final JobRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final InterviewRepository interviewRepository;
    private final InterviewFeedbackRepository interviewFeedbackRepository;

    @Override
    public AnalyticsDashboardDto getDashboardAnalytics() {
        Map<String, Long> interviewsByStatus = new LinkedHashMap<>();
        for (InterviewStatus status : InterviewStatus.values()) {
            interviewsByStatus.put(status.name(), interviewRepository.countByStatus(status));
        }

        return AnalyticsDashboardDto.builder()
                .totalJobs(getTotalJobs())
                .totalApplications(getTotalApplications())
                .totalInterviews(getTotalInterviews())
                .totalHires(getTotalHires())
                .interviewsThisWeek(getInterviewsThisWeek())
                .averageInterviewScore(getAverageInterviewScore())
                .completedEvaluationsCount(interviewFeedbackRepository.countByInterviewStatus(InterviewStatus.COMPLETED))
                .applicationsPerJob(getApplicationsPerJob())
                .hiringFunnel(getHiringFunnel())
                .interviewsByStatus(interviewsByStatus)
                .build();
    }

    @Override
    public long getTotalJobs() {
        return jobRepository.count();
    }

    @Override
    public long getTotalApplications() {
        return applicationRepository.count();
    }

    @Override
    public long getTotalInterviews() {
        return interviewRepository.count();
    }

    @Override
    public long getTotalHires() {
        return applicationRepository.countByStatus(ApplicationStatus.HIRED);
    }

    @Override
    public List<JobApplicationCountDto> getApplicationsPerJob() {
        Map<Long, Long> countsByJobId = new HashMap<>();
        for (Object[] row : applicationRepository.countApplicationsGroupedByJobId()) {
            if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                countsByJobId.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
            }
        }

        List<Job> allJobs = jobRepository.findAll();
        return allJobs.stream()
                .map(job -> JobApplicationCountDto.builder()
                        .jobId(job.getId())
                        .jobTitle(job.getTitle())
                        .department(job.getDepartment())
                        .active(job.getActive())
                        .applicationCount(countsByJobId.getOrDefault(job.getId(), 0L))
                        .build())
                .sorted(Comparator
                        .comparingLong(JobApplicationCountDto::getApplicationCount).reversed()
                        .thenComparing(JobApplicationCountDto::getJobTitle, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
    }

    @Override
    public Map<String, Long> getHiringFunnel() {
        Map<String, Long> funnel = new LinkedHashMap<>();
        for (ApplicationStatus status : ApplicationStatus.values()) {
            funnel.put(status.name(), 0L);
        }

        for (Object[] row : applicationRepository.countApplicationsByStatus()) {
            if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                String statusKey = row[0] instanceof ApplicationStatus s ? s.name() : row[0].toString();
                funnel.put(statusKey, ((Number) row[1]).longValue());
            }
        }

        return funnel;
    }

    @Override
    public long getInterviewsThisWeek() {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay();
        LocalDateTime endOfWeek = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(LocalTime.MAX);

        return interviewRepository.countByStatusAndScheduledAtBetween(
                InterviewStatus.SCHEDULED, startOfWeek, endOfWeek);
    }

    @Override
    public Double getAverageInterviewScore() {
        Double average = interviewFeedbackRepository.findAverageOverallScoreByInterviewStatus(InterviewStatus.COMPLETED);
        if (average == null) {
            return null;
        }
        return Math.round(average * 100.0) / 100.0;
    }
}
