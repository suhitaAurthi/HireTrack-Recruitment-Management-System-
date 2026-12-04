package com.rms;

import com.rms.dto.AnalyticsDashboardDto;
import com.rms.entity.ApplicationStatus;
import com.rms.entity.InterviewStatus;
import com.rms.entity.Job;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.InterviewRepository;
import com.rms.repository.JobRepository;
import com.rms.service.impl.AnalyticsServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock private JobRepository jobRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private InterviewRepository interviewRepository;
    @Mock private InterviewFeedbackRepository interviewFeedbackRepository;

    @InjectMocks private AnalyticsServiceImpl analyticsService;

    @Test
    @DisplayName("Should return accurate KPI counts from repositories")
    void dashboardCounts_matchRepositoryTotals() {
        when(jobRepository.count()).thenReturn(5L);
        when(applicationRepository.count()).thenReturn(20L);
        when(interviewRepository.count()).thenReturn(9L);
        when(applicationRepository.countByStatus(ApplicationStatus.HIRED)).thenReturn(3L);
        when(interviewRepository.countByStatusAndScheduledAtBetween(eq(InterviewStatus.SCHEDULED), any(), any()))
                .thenReturn(4L);
        when(interviewRepository.countByStatus(InterviewStatus.SCHEDULED)).thenReturn(4L);
        when(interviewRepository.countByStatus(InterviewStatus.COMPLETED)).thenReturn(4L);
        when(interviewRepository.countByStatus(InterviewStatus.CANCELLED)).thenReturn(1L);
        when(interviewFeedbackRepository.findAverageOverallScoreByInterviewStatus(InterviewStatus.COMPLETED))
                .thenReturn(84.25);
        when(interviewFeedbackRepository.countByInterviewStatus(InterviewStatus.COMPLETED)).thenReturn(4L);
        when(jobRepository.findAll()).thenReturn(List.of(
                Job.builder().id(1L).title("Backend Engineer").department("Engineering").active(true).build()
        ));
        when(applicationRepository.countApplicationsGroupedByJobId()).thenReturn(List.<Object[]>of(new Object[]{1L, 20L}));
        when(applicationRepository.countApplicationsByStatus()).thenReturn(List.of());
        when(interviewRepository.countDistinctApplicationsWithInterviewAndStatusIn(any())).thenReturn(0L);

        AnalyticsDashboardDto dashboard = analyticsService.getDashboardAnalytics();

        assertThat(dashboard.getTotalJobs()).isEqualTo(5L);
        assertThat(dashboard.getTotalApplications()).isEqualTo(20L);
        assertThat(dashboard.getTotalInterviews()).isEqualTo(9L);
        assertThat(dashboard.getTotalHires()).isEqualTo(3L);
        assertThat(dashboard.getInterviewsThisWeek()).isEqualTo(4L);
    }

    @Test
    @DisplayName("Should return complete application status distribution including zero-count statuses")
    void applicationStatusDistribution_includesEveryStatus() {
        when(applicationRepository.countApplicationsByStatus()).thenReturn(List.of(
                new Object[]{ApplicationStatus.SUBMITTED, 6L},
                new Object[]{ApplicationStatus.SHORTLISTED, 4L},
                new Object[]{ApplicationStatus.INTERVIEW_SCHEDULED, 3L},
                new Object[]{ApplicationStatus.HIRED, 2L},
                new Object[]{ApplicationStatus.REJECTED, 5L}
        ));

        Map<String, Long> distribution = analyticsService.getHiringFunnel();

        assertThat(distribution).containsEntry("SUBMITTED", 6L);
        assertThat(distribution).containsEntry("UNDER_REVIEW", 0L);
        assertThat(distribution).containsEntry("SHORTLISTED", 4L);
        assertThat(distribution).containsEntry("INTERVIEW_SCHEDULED", 3L);
        assertThat(distribution).containsEntry("HIRED", 2L);
        assertThat(distribution).containsEntry("REJECTED", 5L);
        assertThat(distribution).containsEntry("WITHDRAWN", 0L);
    }

    @Test
    @DisplayName("Should compute rounded average score and return null when no completed feedback exists")
    void averageScore_roundsProperlyAndHandlesEmpty() {
        when(interviewFeedbackRepository.findAverageOverallScoreByInterviewStatus(InterviewStatus.COMPLETED))
                .thenReturn(88.333333);
        assertThat(analyticsService.getAverageInterviewScore()).isEqualTo(88.33);

        when(interviewFeedbackRepository.findAverageOverallScoreByInterviewStatus(InterviewStatus.COMPLETED))
                .thenReturn(null);
        assertThat(analyticsService.getAverageInterviewScore()).isNull();
    }
}
