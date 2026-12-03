package com.rms.service;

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
import com.rms.service.impl.AnalyticsServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceImplTest {

    @Mock private JobRepository jobRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private InterviewRepository interviewRepository;
    @Mock private InterviewFeedbackRepository interviewFeedbackRepository;

    @InjectMocks private AnalyticsServiceImpl analyticsService;

    @Test
    void getDashboardAnalytics_aggregatesAllEightMetricsFromRepositories() {
        when(jobRepository.count()).thenReturn(3L);
        when(applicationRepository.count()).thenReturn(12L);
        when(interviewRepository.count()).thenReturn(7L);
        when(applicationRepository.countByStatus(ApplicationStatus.HIRED)).thenReturn(2L);
        when(interviewRepository.countByStatusAndScheduledAtBetween(eq(InterviewStatus.SCHEDULED), any(), any()))
                .thenReturn(4L);
        when(interviewRepository.countByStatus(InterviewStatus.SCHEDULED)).thenReturn(4L);
        when(interviewRepository.countByStatus(InterviewStatus.COMPLETED)).thenReturn(2L);
        when(interviewRepository.countByStatus(InterviewStatus.CANCELLED)).thenReturn(1L);
        when(interviewFeedbackRepository.findAverageOverallScoreByInterviewStatus(InterviewStatus.COMPLETED))
                .thenReturn(86.666666);
        when(interviewFeedbackRepository.countByInterviewStatus(InterviewStatus.COMPLETED)).thenReturn(2L);

        Job backend = Job.builder().id(1L).title("Backend Engineer").department("Engineering").active(true).build();
        Job designer = Job.builder().id(2L).title("Product Designer").department("Design").active(true).build();
        Job intern = Job.builder().id(3L).title("QA Intern").department("QA").active(false).build();
        when(jobRepository.findAll()).thenReturn(List.of(intern, backend, designer));
        when(applicationRepository.countApplicationsGroupedByJobId()).thenReturn(List.of(
                new Object[]{1L, 8L},
                new Object[]{2L, 4L}
        ));

        when(applicationRepository.countApplicationsByStatus()).thenReturn(List.of(
                new Object[]{ApplicationStatus.SUBMITTED, 5L},
                new Object[]{ApplicationStatus.SHORTLISTED, 3L},
                new Object[]{ApplicationStatus.INTERVIEW_SCHEDULED, 2L},
                new Object[]{ApplicationStatus.HIRED, 2L}
        ));
        when(interviewRepository.countDistinctApplicationsWithInterviewAndStatusIn(any())).thenReturn(0L);

        AnalyticsDashboardDto dashboard = analyticsService.getDashboardAnalytics();

        assertThat(dashboard.getTotalJobs()).isEqualTo(3L);
        assertThat(dashboard.getTotalApplications()).isEqualTo(12L);
        assertThat(dashboard.getTotalInterviews()).isEqualTo(7L);
        assertThat(dashboard.getTotalHires()).isEqualTo(2L);
        assertThat(dashboard.getInterviewsThisWeek()).isEqualTo(4L);
        assertThat(dashboard.getAverageInterviewScore()).isEqualTo(86.67);
        assertThat(dashboard.getCompletedEvaluationsCount()).isEqualTo(2L);

        // Applications per job sorted descending, including jobs with 0 applications
        List<JobApplicationCountDto> perJob = dashboard.getApplicationsPerJob();
        assertThat(perJob).hasSize(3);
        assertThat(perJob.get(0).getJobTitle()).isEqualTo("Backend Engineer");
        assertThat(perJob.get(0).getApplicationCount()).isEqualTo(8L);
        assertThat(perJob.get(1).getJobTitle()).isEqualTo("Product Designer");
        assertThat(perJob.get(1).getApplicationCount()).isEqualTo(4L);
        assertThat(perJob.get(2).getJobTitle()).isEqualTo("QA Intern");
        assertThat(perJob.get(2).getApplicationCount()).isEqualTo(0L);

        // Hiring funnel preserves all ApplicationStatus stages in order, defaulting absent ones to 0
        Map<String, Long> funnel = dashboard.getHiringFunnel();
        assertThat(funnel).containsExactly(
                Map.entry("SUBMITTED", 5L),
                Map.entry("UNDER_REVIEW", 0L),
                Map.entry("SHORTLISTED", 3L),
                Map.entry("INTERVIEW_SCHEDULED", 2L),
                Map.entry("HIRED", 2L),
                Map.entry("REJECTED", 0L),
                Map.entry("WITHDRAWN", 0L)
        );
    }

    @Test
    void getInterviewsThisWeek_queriesMondayThroughSundayForScheduledInterviews() {
        when(interviewRepository.countByStatusAndScheduledAtBetween(eq(InterviewStatus.SCHEDULED), any(), any()))
                .thenReturn(3L);

        long count = analyticsService.getInterviewsThisWeek();

        assertThat(count).isEqualTo(3L);

        ArgumentCaptor<LocalDateTime> startCap = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> endCap = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(interviewRepository).countByStatusAndScheduledAtBetween(
                eq(InterviewStatus.SCHEDULED), startCap.capture(), endCap.capture());

        assertThat(startCap.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(endCap.getValue().getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        assertThat(endCap.getValue()).isAfter(startCap.getValue());
    }

    @Test
    void getAverageInterviewScore_returnsNullWhenNoCompletedFeedbackExists() {
        when(interviewFeedbackRepository.findAverageOverallScoreByInterviewStatus(InterviewStatus.COMPLETED))
                .thenReturn(null);

        assertThat(analyticsService.getAverageInterviewScore()).isNull();
    }

    @Test
    void getHiringFunnelReport_calculatesTrueReachedStageCountsAndConversions() {
        // 15 total applications:
        // 3 SUBMITTED, 2 UNDER_REVIEW, 2 SHORTLISTED (1 had interview), 2 INTERVIEW_SCHEDULED,
        // 2 HIRED, 3 REJECTED (2 rejected after interview, 1 before), 1 WITHDRAWN (0 interviews).
        when(applicationRepository.countApplicationsByStatus()).thenReturn(List.of(
                new Object[]{ApplicationStatus.SUBMITTED, 3L},
                new Object[]{ApplicationStatus.UNDER_REVIEW, 2L},
                new Object[]{ApplicationStatus.SHORTLISTED, 2L},
                new Object[]{ApplicationStatus.INTERVIEW_SCHEDULED, 2L},
                new Object[]{ApplicationStatus.HIRED, 2L},
                new Object[]{ApplicationStatus.REJECTED, 3L},
                new Object[]{ApplicationStatus.WITHDRAWN, 1L}
        ));
        // 2 applications outside SHORTLISTED/INTERVIEW/HIRED had an interview (the 2 rejected post-interview)
        // 3 applications outside INTERVIEW/HIRED had an interview (those 2 + 1 currently SHORTLISTED)
        when(interviewRepository.countDistinctApplicationsWithInterviewAndStatusIn(any()))
                .thenReturn(2L, 3L);

        HiringFunnelReportDto report = analyticsService.getHiringFunnelReport();

        assertThat(report.getStages()).hasSize(4);

        HiringFunnelStageDto applied = report.getStages().get(0);
        HiringFunnelStageDto shortlisted = report.getStages().get(1);
        HiringFunnelStageDto interview = report.getStages().get(2);
        HiringFunnelStageDto selected = report.getStages().get(3);

        // Strictly monotonic reached counts: 15 >= 8 >= 7 >= 2
        assertThat(applied.getStage()).isEqualTo("Applied");
        assertThat(applied.getReachedCount()).isEqualTo(15L);
        assertThat(applied.getPercentageOfApplied()).isEqualTo(100.0);

        assertThat(shortlisted.getStage()).isEqualTo("Shortlisted");
        assertThat(shortlisted.getReachedCount()).isEqualTo(8L);
        assertThat(shortlisted.getCurrentStatusCount()).isEqualTo(2L);
        assertThat(shortlisted.getConversionFromPrevious()).isEqualTo(53.3);

        assertThat(interview.getStage()).isEqualTo("Interview");
        assertThat(interview.getReachedCount()).isEqualTo(7L);
        assertThat(interview.getCurrentStatusCount()).isEqualTo(2L);
        assertThat(interview.getConversionFromPrevious()).isEqualTo(87.5);

        assertThat(selected.getStage()).isEqualTo("Selected");
        assertThat(selected.getReachedCount()).isEqualTo(2L);
        assertThat(selected.getConversionFromPrevious()).isEqualTo(28.6);

        // Terminal outcomes tracked separately
        assertThat(report.getRejectedCount()).isEqualTo(3L);
        assertThat(report.getRejectedPercentage()).isEqualTo(20.0);
        assertThat(report.getWithdrawnCount()).isEqualTo(1L);
        assertThat(report.getWithdrawnPercentage()).isEqualTo(6.7);
        assertThat(report.getTransitionRules()).isNotEmpty();
    }

    @Test
    void getHiringFunnelReport_handlesEmptyDatabaseWithoutDivisionByZero() {
        when(applicationRepository.countApplicationsByStatus()).thenReturn(List.of());
        when(interviewRepository.countDistinctApplicationsWithInterviewAndStatusIn(any())).thenReturn(0L);

        HiringFunnelReportDto report = analyticsService.getHiringFunnelReport();

        assertThat(report.getStages()).allSatisfy(stage -> {
            assertThat(stage.getReachedCount()).isZero();
            assertThat(stage.getPercentageOfApplied()).isEqualTo(0.0);
            assertThat(stage.getConversionFromPrevious()).isEqualTo(0.0);
        });
        assertThat(report.getRejectedCount()).isZero();
        assertThat(report.getRejectedPercentage()).isEqualTo(0.0);
    }
}
