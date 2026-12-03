package com.rms.controller;

import com.rms.config.SecurityConfig;
import com.rms.dto.CandidateRankingDto;
import com.rms.dto.JobRankingResponseDto;
import com.rms.entity.Job;
import com.rms.entity.Recommendation;
import com.rms.exception.GlobalExceptionHandler;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.JobRepository;
import com.rms.service.RankingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RankingController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class RankingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RankingService rankingService;

    @MockBean
    private JobRepository jobRepository;

    @Test
    @DisplayName("GET /api/rankings/job/{jobId} - Anonymous gets 401")
    void shouldRejectAnonymous() throws Exception {
        mockMvc.perform(get("/api/rankings/job/10"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("GET /api/rankings/job/{jobId} - Candidate is forbidden")
    void shouldForbidCandidate() throws Exception {
        mockMvc.perform(get("/api/rankings/job/10"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(rankingService);
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/rankings/job/{jobId} - Recruiter gets ranked and unscored candidates")
    void shouldReturnJobRanking() throws Exception {
        CandidateRankingDto top = CandidateRankingDto.builder()
                .rank(1)
                .applicationId(1L)
                .candidateName("Candidate A")
                .jobId(10L)
                .jobTitle("Backend Engineer")
                .averageScore(92.0)
                .recommendation(Recommendation.HIRE)
                .evaluationCount(2)
                .build();

        CandidateRankingDto unscored = CandidateRankingDto.builder()
                .rank(null)
                .applicationId(2L)
                .candidateName("Candidate B")
                .jobId(10L)
                .jobTitle("Backend Engineer")
                .averageScore(null)
                .evaluationCount(0)
                .build();

        JobRankingResponseDto report = JobRankingResponseDto.builder()
                .jobId(10L)
                .jobTitle("Backend Engineer")
                .totalApplicants(2)
                .rankedCount(1)
                .unscoredCount(1)
                .highestScore(92.0)
                .rankedCandidates(List.of(top))
                .unscoredCandidates(List.of(unscored))
                .build();

        when(rankingService.getJobRanking(10L)).thenReturn(report);

        mockMvc.perform(get("/api/rankings/job/10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobTitle").value("Backend Engineer"))
                .andExpect(jsonPath("$.rankedCandidates[0].rank").value(1))
                .andExpect(jsonPath("$.rankedCandidates[0].averageScore").value(92.0))
                .andExpect(jsonPath("$.rankedCandidates[0].recommendation").value("HIRE"))
                .andExpect(jsonPath("$.unscoredCandidates[0].candidateName").value("Candidate B"))
                .andExpect(jsonPath("$.unscoredCandidates[0].averageScore").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("GET /api/rankings/job/{jobId} - Missing job returns 404")
    void shouldReturn404WhenJobMissing() throws Exception {
        when(rankingService.getJobRanking(999L)).thenThrow(new ResourceNotFoundException("Job not found"));

        mockMvc.perform(get("/api/rankings/job/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/rankings/jobs - Lists jobs for selector")
    void shouldListJobsForRanking() throws Exception {
        when(jobRepository.findAll(any(Sort.class)))
                .thenReturn(List.of(Job.builder().id(10L).title("Backend Engineer").active(true).build()));

        mockMvc.perform(get("/api/rankings/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(10))
                .andExpect(jsonPath("$[0].title").value("Backend Engineer"));
    }
}
