package com.rms.service;

import com.rms.dto.AnalyticsDashboardDto;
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
}
