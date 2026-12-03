package com.rms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rms.config.SecurityConfig;
import com.rms.dto.InterviewFeedbackRequestDto;
import com.rms.dto.InterviewFeedbackResponseDto;
import com.rms.entity.*;
import com.rms.exception.GlobalExceptionHandler;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.InterviewRepository;
import com.rms.service.InterviewFeedbackService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = FeedbackController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class FeedbackControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private InterviewFeedbackService feedbackService;

    @MockBean
    private InterviewRepository interviewRepository;

    private InterviewFeedbackResponseDto sampleResponse;
    private Interview sampleInterview;

    @BeforeEach
    void setUp() {
        User candidate = User.builder().id(1L).username("ana").email("ana@test.com").firstName("Ana").lastName("Roy").build();
        CandidateProfile profile = CandidateProfile.builder().id(10L).user(candidate).build();
        Job job = Job.builder().id(20L).title("Backend Engineer").build();
        Application application = Application.builder().id(30L).candidateProfile(profile).job(job).build();
        User recruiter = User.builder().id(2L).username("rita").firstName("Rita").lastName("Khan").build();

        sampleInterview = Interview.builder()
                .id(100L)
                .application(application)
                .interviewer(recruiter)
                .scheduledAt(LocalDateTime.now().plusDays(1))
                .mode(InterviewMode.ONLINE)
                .status(InterviewStatus.SCHEDULED)
                .build();

        sampleResponse = InterviewFeedbackResponseDto.builder()
                .id(50L)
                .interviewId(100L)
                .applicationId(30L)
                .jobId(20L)
                .jobTitle("Backend Engineer")
                .candidateId(10L)
                .candidateFullName("Ana Roy")
                .candidateEmail("ana@test.com")
                .interviewerId(2L)
                .interviewerFullName("Rita Khan")
                .technicalScore(85.0)
                .communicationScore(90.0)
                .overallScore(87.5)
                .comments("Solid fundamentals.")
                .recommendation(Recommendation.HIRE)
                .build();
    }

    private InterviewFeedbackRequestDto sampleRequest() {
        return InterviewFeedbackRequestDto.builder()
                .interviewId(100L)
                .technicalScore(85.0)
                .communicationScore(90.0)
                .comments("Solid fundamentals.")
                .recommendation(Recommendation.HIRE)
                .build();
    }

    @Test
    @DisplayName("GET /api/feedback/form - Anonymous user gets 401")
    void shouldRejectAnonymous() throws Exception {
        mockMvc.perform(get("/api/feedback/form").param("interviewId", "100"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("POST /api/feedback - Candidate is forbidden from submitting feedback")
    void shouldForbidCandidateSubmittingFeedback() throws Exception {
        mockMvc.perform(post("/api/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(feedbackService);
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("GET /api/feedback/{id} - Candidate is forbidden from viewing internal feedback")
    void shouldForbidCandidateViewingFeedback() throws Exception {
        mockMvc.perform(get("/api/feedback/50"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(feedbackService);
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/feedback/form - Displays feedback form metadata when no feedback exists yet")
    void shouldGetFeedbackFormForNewEvaluation() throws Exception {
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(sampleInterview));
        when(feedbackService.getFeedbackByInterviewId(100L))
                .thenThrow(new ResourceNotFoundException("Feedback not found"));

        mockMvc.perform(get("/api/feedback/form").param("interviewId", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interviewId").value(100))
                .andExpect(jsonPath("$.candidateFullName").value("Ana Roy"))
                .andExpect(jsonPath("$.jobTitle").value("Backend Engineer"))
                .andExpect(jsonPath("$.minScore").value(0.0))
                .andExpect(jsonPath("$.maxScore").value(100.0))
                .andExpect(jsonPath("$.existingFeedback").doesNotExist());
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/feedback/form - Includes existing feedback for edit mode")
    void shouldGetFeedbackFormWithExistingFeedback() throws Exception {
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(sampleInterview));
        when(feedbackService.getFeedbackByInterviewId(100L)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/feedback/form").param("interviewId", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.existingFeedback.id").value(50))
                .andExpect(jsonPath("$.existingFeedback.overallScore").value(87.5));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/feedback/form - Missing interview returns 404")
    void shouldReturn404WhenFormInterviewMissing() throws Exception {
        when(interviewRepository.findById(999L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/feedback/form").param("interviewId", "999"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("POST /api/feedback - Submits evaluation and returns 201 Created")
    void shouldSubmitFeedback() throws Exception {
        when(feedbackService.submitFeedback(any(InterviewFeedbackRequestDto.class))).thenReturn(sampleResponse);

        mockMvc.perform(post("/api/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest())))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/feedback/50"))
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.overallScore").value(87.5))
                .andExpect(jsonPath("$.recommendation").value("HIRE"));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("POST /api/feedback - Score above 100 returns 400 Bad Request")
    void shouldRejectOutOfRangeScore() throws Exception {
        InterviewFeedbackRequestDto invalid = sampleRequest();
        invalid.setTechnicalScore(105.0);

        mockMvc.perform(post("/api/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.technicalScore").exists());

        verifyNoInteractions(feedbackService);
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/feedback/{id} - Views feedback details")
    void shouldGetFeedbackById() throws Exception {
        when(feedbackService.getFeedbackById(50L)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/feedback/50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.overallScore").value(87.5));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/feedback/interview/{interviewId} - Views feedback by interview")
    void shouldGetFeedbackByInterviewId() throws Exception {
        when(feedbackService.getFeedbackByInterviewId(100L)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/feedback/interview/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interviewId").value(100));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("GET /api/feedback?applicationId=30 - Lists feedback for an application")
    void shouldGetFeedbackByApplication() throws Exception {
        when(feedbackService.getFeedbackByApplicationId(30L)).thenReturn(List.of(sampleResponse));

        mockMvc.perform(get("/api/feedback").param("applicationId", "30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].applicationId").value(30));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("PUT /api/feedback/{id} - Updates feedback where permitted")
    void shouldUpdateFeedback() throws Exception {
        sampleResponse.setOverallScore(75.0);
        sampleResponse.setRecommendation(Recommendation.HOLD);
        when(feedbackService.updateFeedback(eq(50L), any(InterviewFeedbackRequestDto.class))).thenReturn(sampleResponse);

        mockMvc.perform(put("/api/feedback/50")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallScore").value(75.0))
                .andExpect(jsonPath("$.recommendation").value("HOLD"));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("PATCH /api/feedback/{id}/recommendation - Updates recommendation only")
    void shouldSaveRecommendation() throws Exception {
        sampleResponse.setRecommendation(Recommendation.REJECT);
        when(feedbackService.saveRecommendation(50L, Recommendation.REJECT)).thenReturn(sampleResponse);

        mockMvc.perform(patch("/api/feedback/50/recommendation").param("recommendation", "REJECT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recommendation").value("REJECT"));
    }
}
