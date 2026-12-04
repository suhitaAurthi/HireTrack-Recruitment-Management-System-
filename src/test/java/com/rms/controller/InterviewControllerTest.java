package com.rms.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rms.config.SecurityConfig;
import com.rms.dto.InterviewCandidateOptionDto;
import com.rms.dto.InterviewFormDto;
import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.dto.InterviewVacancyOptionDto;
import com.rms.dto.UserResponseDto;
import com.rms.entity.InterviewMode;
import com.rms.entity.InterviewStatus;
import com.rms.entity.JobStatus;
import com.rms.exception.GlobalExceptionHandler;
import com.rms.exception.ResourceNotFoundException;
import com.rms.service.InterviewService;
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
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = InterviewController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class InterviewControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private InterviewService interviewService;

    private InterviewResponseDto sampleResponse;
    private LocalDateTime scheduledTime;

    @BeforeEach
    void setUp() {
        scheduledTime = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        sampleResponse = InterviewResponseDto.builder()
                .id(1L)
                .applicationId(10L)
                .jobId(5L)
                .jobTitle("Software Engineer")
                .candidateId(20L)
                .candidateFullName("John Doe")
                .candidateEmail("john@example.com")
                .interviewerId(2L)
                .interviewerFullName("Alice Recruiter")
                .scheduledAt(scheduledTime)
                .durationMinutes(60)
                .endsAt(scheduledTime.plusMinutes(60))
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.example.com/xyz")
                .status(InterviewStatus.SCHEDULED)
                .build();
    }

    private InterviewRequestDto sampleRequest() {
        return InterviewRequestDto.builder()
                .applicationId(10L)
                .interviewerId(2L)
                .scheduledAt(scheduledTime)
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.example.com/xyz")
                .build();
    }

    @Test
    @DisplayName("GET /api/interviews - Anonymous user gets 401")
    void shouldRejectAnonymous() throws Exception {
        mockMvc.perform(get("/api/interviews"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/interviews - Recruiter can display all interviews")
    void shouldGetAllInterviews() throws Exception {
        when(interviewService.getAllInterviews()).thenReturn(List.of(sampleResponse));

        mockMvc.perform(get("/api/interviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].jobTitle").value("Software Engineer"));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/interviews?applicationId=10 - Can filter interviews by application")
    void shouldGetInterviewsByApplication() throws Exception {
        when(interviewService.getInterviewsByApplication(10L)).thenReturn(List.of(sampleResponse));

        mockMvc.perform(get("/api/interviews").param("applicationId", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].applicationId").value(10));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("GET /api/interviews/form - Opening scheduling form metadata")
    void shouldGetInterviewForm() throws Exception {
        InterviewFormDto formDto = InterviewFormDto.builder()
                .applicationId(10L)
                .jobId(5L)
                .jobTitle("Software Engineer")
                .candidateFullName("John Doe")
                .currentRecruiterId(2L)
                .currentRecruiterName("Alice Recruiter")
                .eligibleVacancies(List.of(InterviewVacancyOptionDto.builder()
                        .jobId(5L).title("Software Engineer").status(JobStatus.PUBLISHED).build()))
                .eligibleCandidates(List.of(InterviewCandidateOptionDto.builder()
                        .applicationId(10L).candidateId(20L).candidateFullName("John Doe")
                        .jobId(5L).jobTitle("Software Engineer").build()))
                .eligibleInterviewers(List.of(UserResponseDto.builder()
                        .id(2L).username("alice").firstName("Alice").lastName("Recruiter")
                        .enabled(true).roles(Set.of("ROLE_RECRUITER")).build()))
                .availableModes(List.of(InterviewMode.ONLINE, InterviewMode.ONSITE))
                .defaultDurationMinutes(60)
                .build();

        when(interviewService.getInterviewFormMetadata(10L, null)).thenReturn(formDto);

        mockMvc.perform(get("/api/interviews/form").param("applicationId", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationId").value(10))
                .andExpect(jsonPath("$.jobTitle").value("Software Engineer"))
                .andExpect(jsonPath("$.candidateFullName").value("John Doe"))
                .andExpect(jsonPath("$.eligibleVacancies[0].title").value("Software Engineer"))
                .andExpect(jsonPath("$.eligibleCandidates[0].candidateFullName").value("John Doe"))
                .andExpect(jsonPath("$.eligibleInterviewers[0].username").value("alice"));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("POST /api/interviews - Saving an interview returns 201 Created")
    void shouldSaveInterview() throws Exception {
        when(interviewService.scheduleInterview(any(InterviewRequestDto.class))).thenReturn(sampleResponse);

        mockMvc.perform(post("/api/interviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest())))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/interviews/1"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("SCHEDULED"));
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("POST /api/interviews - Candidate is forbidden from scheduling interviews")
    void shouldForbidCandidateFromScheduling() throws Exception {
        mockMvc.perform(post("/api/interviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest())))
                .andExpect(status().isForbidden());

        verifyNoInteractions(interviewService);
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("PUT /api/interviews/{id} - Editing an interview")
    void shouldUpdateInterview() throws Exception {
        when(interviewService.updateInterview(eq(1L), any(InterviewRequestDto.class))).thenReturn(sampleResponse);

        mockMvc.perform(put("/api/interviews/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(sampleRequest())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @WithMockUser(roles = "RECRUITER")
    @DisplayName("PUT /api/interviews/{id}/cancel - Cancelling an interview")
    void shouldCancelInterview() throws Exception {
        sampleResponse.setStatus(InterviewStatus.CANCELLED);
        when(interviewService.cancelInterview(1L)).thenReturn(sampleResponse);

        mockMvc.perform(put("/api/interviews/1/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("GET /api/interviews/{id} - Viewing interview details")
    void shouldGetInterviewById() throws Exception {
        when(interviewService.getInterviewById(1L)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/interviews/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.jobTitle").value("Software Engineer"));
    }

    @Test
    @WithMockUser(roles = "CANDIDATE")
    @DisplayName("GET /api/interviews/{id} - Nonexistent interview returns 404")
    void shouldReturn404WhenNotFound() throws Exception {
        when(interviewService.getInterviewById(999L)).thenThrow(new ResourceNotFoundException("Interview not found with ID: 999"));

        mockMvc.perform(get("/api/interviews/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not Found"));
    }
}
