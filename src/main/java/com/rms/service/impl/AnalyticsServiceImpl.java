package com.rms.service.impl;

import com.rms.dto.AnalyticsDashboardDto;
import com.rms.dto.HiringFunnelReportDto;
import com.rms.dto.HiringFunnelStageDto;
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
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Computes recruitment analytics metrics strictly via JPA repositories so
 * controllers remain thin and free of database or aggregation logic.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnalyticsServiceImpl implements AnalyticsService {

    /** Statuses outside SHORTLISTED/INTERVIEW_SCHEDULED/HIRED whose applications may still have reached interview. */
    private static final Set<ApplicationStatus> NON_SHORTLISTED_OR_TERMINAL = EnumSet.of(
            ApplicationStatus.SUBMITTED,
            ApplicationStatus.UNDER_REVIEW,
            ApplicationStatus.REJECTED,
            ApplicationStatus.WITHDRAWN
    );

    /** Statuses outside INTERVIEW_SCHEDULED/HIRED whose applications may still have an interview record. */
    private static final Set<ApplicationStatus> NON_INTERVIEW_OR_HIRED = EnumSet.of(
            ApplicationStatus.SUBMITTED,
            ApplicationStatus.UNDER_REVIEW,
            ApplicationStatus.SHORTLISTED,
            ApplicationStatus.REJECTED,
            ApplicationStatus.WITHDRAWN
    );

    private static final List<String> FUNNEL_TRANSITION_RULES = List.of(
            "Applied: all submitted applications across every status.",
            "Shortlisted: applications currently in SHORTLISTED, INTERVIEW_SCHEDULED, or HIRED, plus any application in another status that reached an interview.",
            "Interview: applications currently in INTERVIEW_SCHEDULED or HIRED, plus any application in another status that has at least one interview record.",
            "Selected: applications currently marked HIRED.",
            "Rejected & Withdrawn: tracked separately as terminal drop-off outcomes."
    );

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

        HiringFunnelReportDto funnelReport = getHiringFunnelReport();

        return AnalyticsDashboardDto.builder()
                .totalJobs(getTotalJobs())
                .totalApplications(getTotalApplications())
                .totalInterviews(getTotalInterviews())
                .totalHires(getTotalHires())
                .interviewsThisWeek(getInterviewsThisWeek())
                .averageInterviewScore(getAverageInterviewScore())
                .completedEvaluationsCount(interviewFeedbackRepository.countByInterviewStatus(InterviewStatus.COMPLETED))
                .applicationsPerJob(getApplicationsPerJob())
                .hiringFunnel(funnelReport.getStatusCounts())
                .hiringFunnelReport(funnelReport)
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
    public HiringFunnelReportDto getHiringFunnelReport() {
        Map<String, Long> statusCounts = getHiringFunnel();

        long submitted = statusCounts.getOrDefault(ApplicationStatus.SUBMITTED.name(), 0L);
        long underReview = statusCounts.getOrDefault(ApplicationStatus.UNDER_REVIEW.name(), 0L);
        long shortlisted = statusCounts.getOrDefault(ApplicationStatus.SHORTLISTED.name(), 0L);
        long interviewScheduled = statusCounts.getOrDefault(ApplicationStatus.INTERVIEW_SCHEDULED.name(), 0L);
        long hired = statusCounts.getOrDefault(ApplicationStatus.HIRED.name(), 0L);
        long rejected = statusCounts.getOrDefault(ApplicationStatus.REJECTED.name(), 0L);
        long withdrawn = statusCounts.getOrDefault(ApplicationStatus.WITHDRAWN.name(), 0L);

        long totalApplied = submitted + underReview + shortlisted + interviewScheduled + hired + rejected + withdrawn;

        // Applications that reached an interview even though their current status moved elsewhere
        // (e.g. rejected after interviewing, or reverted to shortlisted when a round was cancelled).
        long interviewedOutsideShortlisted = interviewRepository
                .countDistinctApplicationsWithInterviewAndStatusIn(NON_SHORTLISTED_OR_TERMINAL);
        long interviewedOutsideInterviewOrHired = interviewRepository
                .countDistinctApplicationsWithInterviewAndStatusIn(NON_INTERVIEW_OR_HIRED);

        long reachedApplied = totalApplied;
        long reachedShortlisted = shortlisted + interviewScheduled + hired + interviewedOutsideShortlisted;
        long reachedInterview = interviewScheduled + hired + interviewedOutsideInterviewOrHired;
        long reachedSelected = hired;

        List<HiringFunnelStageDto> stages = List.of(
                buildStage("Applied", reachedApplied, submitted + underReview, reachedApplied, reachedApplied),
                buildStage("Shortlisted", reachedShortlisted, shortlisted, reachedApplied, reachedApplied),
                buildStage("Interview", reachedInterview, interviewScheduled, reachedApplied, reachedShortlisted),
                buildStage("Selected", reachedSelected, hired, reachedApplied, reachedInterview)
        );

        return HiringFunnelReportDto.builder()
                .stages(stages)
                .rejectedCount(rejected)
                .rejectedPercentage(percent(rejected, reachedApplied))
                .withdrawnCount(withdrawn)
                .withdrawnPercentage(percent(withdrawn, reachedApplied))
                .statusCounts(statusCounts)
                .transitionRules(FUNNEL_TRANSITION_RULES)
                .build();
    }

    private HiringFunnelStageDto buildStage(String name, long reachedCount, long currentStatusCount,
                                            long totalApplied, long previousStageCount) {
        return HiringFunnelStageDto.builder()
                .stage(name)
                .reachedCount(reachedCount)
                .currentStatusCount(currentStatusCount)
                .percentageOfApplied(percent(reachedCount, totalApplied))
                .conversionFromPrevious(percent(reachedCount, previousStageCount))
                .build();
    }

    private static double percent(long part, long whole) {
        if (whole <= 0) {
            return 0.0;
        }
        return Math.round((part * 1000.0) / whole) / 10.0;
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
