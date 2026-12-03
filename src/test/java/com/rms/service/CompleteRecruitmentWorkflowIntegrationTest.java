package com.rms.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rms.dto.*;
import com.rms.entity.ApplicationStatus;
import com.rms.entity.InterviewMode;
import com.rms.entity.Recommendation;
import com.rms.entity.RoleType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack end-to-end integration test executing all 8 cross-team workflow steps
 * through real HTTP endpoints, Spring Security role checks, services, and JPA/H2:
 *
 * 1. Member 1 creates and publishes a job.
 * 2. Member 2 registers candidates, builds profiles, and submits applications.
 * 3. Member 2 updates application status.
 * 4. Member 3 schedules interviews for those applications.
 * 5. Member 3 submits interview feedback (0-100 equal-weighted scoring).
 * 6. Member 3 ranks applicants for the job.
 * 7. Candidates receive notifications for interview & final decision events.
 * 8. Member 3 analytics dashboard displays updated recruitment statistics & hiring funnel.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CompleteRecruitmentWorkflowIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @Test
    @DisplayName("End-to-end 8-step recruitment workflow across Member 1, Member 2, and Member 3")
    void completeEightStepWorkflowEndToEnd() throws Exception {
        // Capture baseline analytics before creating test records
        MvcResult baselineRes = mockMvc.perform(get("/api/analytics/dashboard")
                        .with(user("baseline_admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode baseline = objectMapper.readTree(baselineRes.getResponse().getContentAsString());
        long baseJobs = baseline.get("totalJobs").asLong();
        long baseApps = baseline.get("totalApplications").asLong();
        long baseInterviews = baseline.get("totalInterviews").asLong();
        long baseHires = baseline.get("totalHires").asLong();

        // Register a recruiter account (Member 2 Auth API — starts pending Admin approval)
        MvcResult recReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RegisterRequestDto.builder()
                                .username("e2e_recruiter")
                                .email("e2e_recruiter@hiretrack.com")
                                .password("Secret123!")
                                .firstName("Nadia")
                                .lastName("Islam")
                                .role(RoleType.ROLE_RECRUITER)
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(false))
                .andReturn();
        long recruiterId = objectMapper.readTree(recReg.getResponse().getContentAsString()).get("id").asLong();

        // Admin verifies and approves the newly registered recruiter account
        mockMvc.perform(put("/api/admin/users/" + recruiterId + "/toggle-status")
                        .with(user("baseline_admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));

        // =========================================================================
        // STEP 1 (Member 1): Create and publish a job vacancy
        // =========================================================================
        MvcResult jobCreateRes = mockMvc.perform(post("/api/jobs")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(JobRequestDto.builder()
                                .title("E2E Senior Java Engineer")
                                .department("Engineering")
                                .location("Dhaka")
                                .employmentType("Full-Time")
                                .description("Build HireTrack microservices.")
                                .applicationDeadline(LocalDate.now().plusDays(14))
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.published").value(false))
                .andReturn();
        long jobId = objectMapper.readTree(jobCreateRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/jobs/" + jobId + "/publish")
                        .with(user("e2e_recruiter").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true))
                .andExpect(jsonPath("$.active").value(true));

        // =========================================================================
        // STEP 2 (Member 2): Register candidates, create profiles, and submit applications
        // =========================================================================
        MvcResult aliceReg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RegisterRequestDto.builder()
                                .username("e2e_alice")
                                .email("e2e_alice@hiretrack.com")
                                .password("Secret123!")
                                .firstName("Alice")
                                .lastName("Rahman")
                                .role(RoleType.ROLE_CANDIDATE)
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long aliceUserId = objectMapper.readTree(aliceReg.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RegisterRequestDto.builder()
                                .username("e2e_bob")
                                .email("e2e_bob@hiretrack.com")
                                .password("Secret123!")
                                .firstName("Bob")
                                .lastName("Karim")
                                .role(RoleType.ROLE_CANDIDATE)
                                .build())))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/candidate/profile")
                        .with(user("e2e_alice").roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CandidateProfileRequestDto.builder()
                                .headline("Senior Java Developer")
                                .location("Dhaka")
                                .skills(Set.of("Java", "Spring Boot"))
                                .build())))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/candidate/profile")
                        .with(user("e2e_bob").roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CandidateProfileRequestDto.builder()
                                .headline("Backend Developer")
                                .location("Khulna")
                                .skills(Set.of("Java", "PostgreSQL"))
                                .build())))
                .andExpect(status().isOk());

        MvcResult aliceApplyRes = mockMvc.perform(post("/api/applications/apply")
                        .with(user("e2e_alice").roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationApplyRequestDto.builder()
                                .jobId(jobId)
                                .coverLetter("Excited to join HireTrack!")
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andReturn();
        long aliceAppId = objectMapper.readTree(aliceApplyRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult bobApplyRes = mockMvc.perform(post("/api/applications/apply")
                        .with(user("e2e_bob").roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationApplyRequestDto.builder()
                                .jobId(jobId)
                                .coverLetter("Strong backend experience.")
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andReturn();
        long bobAppId = objectMapper.readTree(bobApplyRes.getResponse().getContentAsString()).get("id").asLong();

        // =========================================================================
        // STEP 3 (Member 2): Recruiter updates application status to SHORTLISTED
        // =========================================================================
        mockMvc.perform(put("/api/applications/" + aliceAppId + "/status")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationStatusUpdateRequestDto.builder()
                                .status(ApplicationStatus.SHORTLISTED)
                                .recruiterNotes("Strong CV, proceed to interview.")
                                .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHORTLISTED"));

        mockMvc.perform(put("/api/applications/" + bobAppId + "/status")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationStatusUpdateRequestDto.builder()
                                .status(ApplicationStatus.SHORTLISTED)
                                .recruiterNotes("Good skills, proceed to interview.")
                                .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHORTLISTED"));

        // =========================================================================
        // STEP 4 (Member 3): Schedule interviews for both shortlisted applicants
        // =========================================================================
        LocalDateTime slot1 = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        MvcResult aliceInterviewRes = mockMvc.perform(post("/api/interviews")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(aliceAppId)
                                .interviewerId(recruiterId)
                                .scheduledAt(slot1)
                                .durationMinutes(60)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.com/e2e-alice")
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andReturn();
        long aliceInterviewId = objectMapper.readTree(aliceInterviewRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult bobInterviewRes = mockMvc.perform(post("/api/interviews")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(bobAppId)
                                .interviewerId(recruiterId)
                                .scheduledAt(slot1.plusHours(2))
                                .durationMinutes(60)
                                .mode(InterviewMode.ONSITE)
                                .location("Conference Room B")
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andReturn();
        long bobInterviewId = objectMapper.readTree(bobInterviewRes.getResponse().getContentAsString()).get("id").asLong();

        // Confirm application status moved to INTERVIEW_SCHEDULED
        mockMvc.perform(get("/api/applications/" + aliceAppId)
                        .with(user("e2e_recruiter").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INTERVIEW_SCHEDULED"));

        // =========================================================================
        // STEP 5 (Member 3): Submit interview feedback (calculates overall score)
        // =========================================================================
        mockMvc.perform(post("/api/feedback")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewFeedbackRequestDto.builder()
                                .interviewId(aliceInterviewId)
                                .technicalScore(94.0)
                                .communicationScore(90.0)
                                .comments("Outstanding architecture answers.")
                                .recommendation(Recommendation.HIRE)
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overallScore").value(92.0))
                .andExpect(jsonPath("$.recommendation").value("HIRE"));

        mockMvc.perform(post("/api/feedback")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewFeedbackRequestDto.builder()
                                .interviewId(bobInterviewId)
                                .technicalScore(80.0)
                                .communicationScore(76.0)
                                .comments("Good effort, needs more experience.")
                                .recommendation(Recommendation.HOLD)
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overallScore").value(78.0))
                .andExpect(jsonPath("$.recommendation").value("HOLD"));

        // =========================================================================
        // STEP 6 (Member 3): Ranking service ranks applicants descending by score
        // =========================================================================
        mockMvc.perform(get("/api/rankings/job/" + jobId)
                        .with(user("e2e_recruiter").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rankedCount").value(2))
                .andExpect(jsonPath("$.unscoredCount").value(0))
                .andExpect(jsonPath("$.rankedCandidates[0].candidateName").value("Alice Rahman"))
                .andExpect(jsonPath("$.rankedCandidates[0].rank").value(1))
                .andExpect(jsonPath("$.rankedCandidates[0].averageScore").value(92.0))
                .andExpect(jsonPath("$.rankedCandidates[0].recommendation").value("HIRE"))
                .andExpect(jsonPath("$.rankedCandidates[1].candidateName").value("Bob Karim"))
                .andExpect(jsonPath("$.rankedCandidates[1].rank").value(2))
                .andExpect(jsonPath("$.rankedCandidates[1].averageScore").value(78.0));

        // =========================================================================
        // STEP 7 (Member 2 + Member 3): Final decisions & candidate notifications
        // =========================================================================
        mockMvc.perform(put("/api/applications/" + aliceAppId + "/status")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationStatusUpdateRequestDto.builder()
                                .status(ApplicationStatus.HIRED)
                                .recruiterNotes("Welcome to the team!")
                                .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HIRED"));

        mockMvc.perform(put("/api/applications/" + bobAppId + "/status")
                        .with(user("e2e_recruiter").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationStatusUpdateRequestDto.builder()
                                .status(ApplicationStatus.REJECTED)
                                .recruiterNotes("Proceeding with top candidate.")
                                .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // Alice checks her notifications (expects 2 unread: INTERVIEW_SCHEDULED + APPLICATION_STATUS_CHANGED)
        mockMvc.perform(get("/api/notifications/unread/count")
                        .with(user("e2e_alice").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));

        MvcResult aliceNotifRes = mockMvc.perform(get("/api/notifications")
                        .with(user("e2e_alice").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andReturn();
        JsonNode aliceNotifs = objectMapper.readTree(aliceNotifRes.getResponse().getContentAsString());
        assertThat(aliceNotifs.get(0).get("recipientId").asLong()).isEqualTo(aliceUserId);

        // Alice marks all notifications as read
        mockMvc.perform(put("/api/notifications/read-all")
                        .with(user("e2e_alice").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(2));

        mockMvc.perform(get("/api/notifications/unread/count")
                        .with(user("e2e_alice").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // =========================================================================
        // STEP 8 (Member 3): Analytics dashboard displays updated statistics & funnel
        // =========================================================================
        mockMvc.perform(get("/analytics/dashboard")
                        .with(user("e2e_recruiter").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/analytics/dashboard.html"));

        MvcResult analyticsRes = mockMvc.perform(get("/api/analytics/dashboard")
                        .with(user("e2e_recruiter").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalJobs").value(baseJobs + 1))
                .andExpect(jsonPath("$.totalApplications").value(baseApps + 2))
                .andExpect(jsonPath("$.totalInterviews").value(baseInterviews + 2))
                .andExpect(jsonPath("$.totalHires").value(baseHires + 1))
                .andExpect(jsonPath("$.hiringFunnelReport.stages.length()").value(4))
                .andReturn();

        JsonNode updated = objectMapper.readTree(analyticsRes.getResponse().getContentAsString());
        assertThat(updated.get("averageInterviewScore").asDouble()).isGreaterThan(0.0);
        // True funnel monotonicity: Applied >= Shortlisted >= Interview >= Selected
        JsonNode stages = updated.get("hiringFunnelReport").get("stages");
        long applied = stages.get(0).get("reachedCount").asLong();
        long shortlisted = stages.get(1).get("reachedCount").asLong();
        long interviewed = stages.get(2).get("reachedCount").asLong();
        long selected = stages.get(3).get("reachedCount").asLong();
        assertThat(applied).isGreaterThanOrEqualTo(shortlisted);
        assertThat(shortlisted).isGreaterThanOrEqualTo(interviewed);
        assertThat(interviewed).isGreaterThanOrEqualTo(selected);
        assertThat(interviewed).isGreaterThanOrEqualTo(2L);
        assertThat(selected).isEqualTo(baseHires + 1);
    }
}
