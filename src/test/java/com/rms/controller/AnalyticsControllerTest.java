package com.rms.controller;

import com.rms.config.SecurityConfig;
import com.rms.dto.AnalyticsDashboardDto;
import com.rms.dto.HiringFunnelReportDto;
import com.rms.dto.HiringFunnelStageDto;
import com.rms.dto.JobApplicationCountDto;
import com.rms.exception.GlobalExceptionHandler;
import com.rms.service.AnalyticsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = AnalyticsController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class AnalyticsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AnalyticsService analyticsService;

    private AnalyticsDashboardDto sampleDashboard() {
        Map<String, Long> funnelMap = new LinkedHashMap<>();
        funnelMap.put("SUBMITTED", 5L);
        funnelMap.put("SHORTLISTED", 3L);
        funnelMap.put("INTERVIEW_SCHEDULED", 2L);
        funnelMap.put("HIRED", 1L);

        HiringFunnelReportDto funnelReport = HiringFunnelReportDto.builder()
                .stages(List.of(
                        HiringFunnelStageDto.builder().stage("Applied").reachedCount(11L).percentageOfApplied(100.0).conversionFromPrevious(100.0).build(),
                        HiringFunnelStageDto.builder().stage("Selected").reachedCount(1L).percentageOfApplied(9.1).conversionFromPrevious(50.0).build()
                ))
                .rejectedCount(0L)
                .withdrawnCount(0L)
                .statusCounts(funnelMap)
                .build();

        return AnalyticsDashboardDto.builder()
                .totalJobs(4L)
                .totalApplications(11L)
                .totalInterviews(6L)
                .totalHires(1L)
                .interviewsThisWeek(2L)
                .averageInterviewScore(88.5)
                .completedEvaluationsCount(3L)
                .applicationsPerJob(List.of(
                        JobApplicationCountDto.builder().jobId(1L).jobTitle("Backend Engineer").applicationCount(7L).build()
                ))
                .hiringFunnel(funnelMap)
                .hiringFunnelReport(funnelReport)
                .interviewsByStatus(Map.of("SCHEDULED", 2L, "COMPLETED", 3L, "CANCELLED", 1L))
                .build();
    }

    @Test
    @DisplayName("GET /analytics/dashboard & /api/analytics/dashboard - Anonymous gets 401")
    void shouldRejectAnonymous() throws Exception {
        mockMvc.perform(get("/analytics/dashboard"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/analytics/dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("Candidate is forbidden from viewing recruitment analytics")
    void shouldForbidCandidate() throws Exception {
        mockMvc.perform(get("/analytics/dashboard"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/analytics/dashboard"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(analyticsService);
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /analytics/dashboard - Recruiter is forwarded to dashboard view")
    void shouldForwardRecruiterToDashboardView() throws Exception {
        mockMvc.perform(get("/analytics/dashboard"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/analytics/dashboard.html"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("GET /api/analytics/dashboard - Admin retrieves full dashboard statistics")
    void shouldReturnDashboardStatistics() throws Exception {
        when(analyticsService.getDashboardAnalytics()).thenReturn(sampleDashboard());

        mockMvc.perform(get("/api/analytics/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalJobs").value(4))
                .andExpect(jsonPath("$.totalApplications").value(11))
                .andExpect(jsonPath("$.totalInterviews").value(6))
                .andExpect(jsonPath("$.totalHires").value(1))
                .andExpect(jsonPath("$.interviewsThisWeek").value(2))
                .andExpect(jsonPath("$.averageInterviewScore").value(88.5))
                .andExpect(jsonPath("$.applicationsPerJob[0].jobTitle").value("Backend Engineer"))
                .andExpect(jsonPath("$.hiringFunnelReport.stages[0].stage").value("Applied"));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/analytics/funnel - Recruiter retrieves hiring funnel report")
    void shouldReturnFunnelReport() throws Exception {
        when(analyticsService.getHiringFunnelReport()).thenReturn(sampleDashboard().getHiringFunnelReport());

        mockMvc.perform(get("/api/analytics/funnel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stages[0].stage").value("Applied"))
                .andExpect(jsonPath("$.stages[0].reachedCount").value(11));
    }
}
