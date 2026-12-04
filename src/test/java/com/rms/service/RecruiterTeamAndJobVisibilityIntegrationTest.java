package com.rms.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rms.dto.*;
import com.rms.entity.*;
import com.rms.repository.JobRepository;
import com.rms.repository.UserRepository;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end integration tests verifying:
 * 1. Job vacancy ownership, recruiter-scoped visibility, admin full access, and public visibility.
 * 2. Distinct job vacancy statuses (DRAFT, PUBLISHED, CLOSED, EXPIRED), automatic expiration,
 *    backend status filtering, and DD/MM/YYYY date formatting.
 * 3. Recruiter team creation, invitations (accept/reject/duplicate checks), admin approval/rejection,
 *    and member removal.
 * 4. Interview scheduling form dropdowns (scoped vacancies, applicants, authorized interviewers)
 *    and backend authorization / validation (vacancy state, candidate-job match, overlap checks).
 * 5. Dual interview notifications (both candidate and assigned interviewer) with interviewId links
 *    and strict user notification isolation.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RecruiterTeamAndJobVisibilityIntegrationTest {

    private static final DateTimeFormatter DD_MM_YYYY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JobRepository jobRepository;

    // --------------------------------------------------------- helper methods

    private long registerAndEnableRecruiter(String username, String firstName, String lastName) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RegisterRequestDto.builder()
                                .username(username)
                                .email(username + "@hiretrack.test")
                                .password("Secret123!")
                                .firstName(firstName)
                                .lastName(lastName)
                                .role(RoleType.ROLE_RECRUITER)
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(reg.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/admin/users/" + id + "/toggle-status")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
        return id;
    }

    private long registerCandidateWithProfile(String username, String firstName, String lastName) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RegisterRequestDto.builder()
                                .username(username)
                                .email(username + "@hiretrack.test")
                                .password("Secret123!")
                                .firstName(firstName)
                                .lastName(lastName)
                                .role(RoleType.ROLE_CANDIDATE)
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long id = objectMapper.readTree(reg.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(post("/api/candidate/profile")
                        .with(user(username).roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(CandidateProfileRequestDto.builder()
                                .headline("Software Engineer")
                                .location("Dhaka")
                                .skills(Set.of("Java", "Spring Boot"))
                                .build())))
                .andExpect(status().isOk());
        return id;
    }

    private JsonNode createJobAs(String recruiterUsername, String title, LocalDate deadline, Long teamId) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/jobs")
                        .with(user(recruiterUsername).roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(JobRequestDto.builder()
                                .title(title)
                                .department("Engineering")
                                .location("Remote")
                                .employmentType("Full-Time")
                                .description("Build scalable recruitment platform services.")
                                .applicationDeadline(deadline)
                                .teamId(teamId)
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private List<Long> extractIds(JsonNode arrayNode) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode n : arrayNode) {
            ids.add(n.get("id").asLong());
        }
        return ids;
    }

    // =========================================================================
    // 1. JOB OWNERSHIP, VISIBILITY, STATUSES, EXPIRATION & DD/MM/YYYY DATES
    // =========================================================================

    @Test
    @DisplayName("Job visibility, ownership, DRAFT/PUBLISHED/CLOSED/EXPIRED filters, and DD/MM/YYYY formatting")
    void jobOwnershipStatusExpirationAndDateFormatting() throws Exception {
        registerAndEnableRecruiter("rec_owner_a", "Ayesha", "Owner");
        registerAndEnableRecruiter("rec_other_b", "Bilal", "Other");
        registerCandidateWithProfile("cand_vis_1", "Celine", "Candidate");

        LocalDate futureDeadline = LocalDate.now().plusDays(10);
        String expectedDeadlineStr = futureDeadline.format(DD_MM_YYYY);
        String expectedPostedStr = LocalDate.now().format(DD_MM_YYYY);

        // Recruiter A creates a DRAFT vacancy and verifies DD/MM/YYYY formatted fields
        JsonNode draftJob = createJobAs("rec_owner_a", "Private Draft Role", futureDeadline, null);
        long draftJobId = draftJob.get("id").asLong();
        assertThat(draftJob.get("status").asText()).isEqualTo("DRAFT");
        assertThat(draftJob.get("deadlineFormatted").asText()).isEqualTo(expectedDeadlineStr);
        assertThat(draftJob.get("postedDateFormatted").asText()).isEqualTo(expectedPostedStr);
        assertThat(draftJob.get("createdByName").asText()).isEqualTo("Ayesha Owner");

        // Recruiter A creates & publishes a second vacancy
        JsonNode pubJob = createJobAs("rec_owner_a", "Published Active Role", futureDeadline, null);
        long pubJobId = pubJob.get("id").asLong();
        mockMvc.perform(put("/api/jobs/" + pubJobId + "/publish")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.published").value(true));

        // Recruiter A creates, publishes, and manually CLOSES a third vacancy
        JsonNode closedJob = createJobAs("rec_owner_a", "Manually Closed Role", futureDeadline, null);
        long closedJobId = closedJob.get("id").asLong();
        mockMvc.perform(put("/api/jobs/" + closedJobId + "/publish")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/jobs/" + closedJobId + "/close")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.active").value(false));

        // Recruiter A creates & publishes a fourth vacancy whose deadline is then backdated to yesterday -> EXPIRED
        JsonNode expJob = createJobAs("rec_owner_a", "Past Deadline Role", futureDeadline, null);
        long expJobId = expJob.get("id").asLong();
        mockMvc.perform(put("/api/jobs/" + expJobId + "/publish")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk());
        Job expEntity = jobRepository.findById(expJobId).orElseThrow();
        expEntity.setApplicationDeadline(LocalDate.now().minusDays(2));
        jobRepository.saveAndFlush(expEntity);

        // Recruiter A sees all 4 of their own vacancies on /api/jobs/manage
        MvcResult recAManage = mockMvc.perform(get("/api/jobs/manage")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        List<Long> recAIds = extractIds(objectMapper.readTree(recAManage.getResponse().getContentAsString()));
        assertThat(recAIds).containsExactlyInAnyOrder(draftJobId, pubJobId, closedJobId, expJobId);

        // Status filter: EXPIRED returns ONLY expired vacancy (distinct from CLOSED)
        MvcResult expiredFiltered = mockMvc.perform(get("/api/jobs/manage?status=EXPIRED")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode expList = objectMapper.readTree(expiredFiltered.getResponse().getContentAsString());
        assertThat(extractIds(expList)).containsExactly(expJobId);
        assertThat(expList.get(0).get("status").asText()).isEqualTo("EXPIRED");

        // Status filter: CLOSED returns ONLY manually closed vacancy (not expired)
        MvcResult closedFiltered = mockMvc.perform(get("/api/jobs/manage?status=CLOSED")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(closedFiltered.getResponse().getContentAsString())))
                .containsExactly(closedJobId);

        // Status filter: DRAFT returns ONLY draft vacancy
        MvcResult draftFiltered = mockMvc.perform(get("/api/jobs/manage?status=DRAFT")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(draftFiltered.getResponse().getContentAsString())))
                .containsExactly(draftJobId);

        // Status filter: PUBLISHED returns ONLY active published vacancy
        MvcResult pubFiltered = mockMvc.perform(get("/api/jobs/manage?status=PUBLISHED")
                        .with(user("rec_owner_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(pubFiltered.getResponse().getContentAsString())))
                .containsExactly(pubJobId);

        // Recruiter B (unrelated) sees ZERO of Recruiter A's vacancies
        MvcResult recBManage = mockMvc.perform(get("/api/jobs/manage")
                        .with(user("rec_other_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(recBManage.getResponse().getContentAsString())))
                .doesNotContain(draftJobId, pubJobId, closedJobId, expJobId);

        // Recruiter B cannot view or edit Recruiter A's private vacancies (403 Forbidden)
        mockMvc.perform(get("/api/jobs/" + draftJobId).with(user("rec_other_b").roles("RECRUITER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/jobs/" + pubJobId).with(user("rec_other_b").roles("RECRUITER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/jobs/" + pubJobId)
                        .with(user("rec_other_b").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(JobRequestDto.builder()
                                .title("Hijacked Title")
                                .department("Engineering")
                                .location("Remote")
                                .employmentType("Full-Time")
                                .description("Unauthorized edit")
                                .applicationDeadline(futureDeadline)
                                .build())))
                .andExpect(status().isForbidden());

        // Admin can see ALL 4 vacancies
        MvcResult adminManage = mockMvc.perform(get("/api/jobs/manage")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(adminManage.getResponse().getContentAsString())))
                .contains(draftJobId, pubJobId, closedJobId, expJobId);

        // Public / Candidate active jobs show ONLY PUBLISHED active vacancy (hides DRAFT, CLOSED, EXPIRED)
        MvcResult publicActive = mockMvc.perform(get("/api/jobs/active")
                        .with(user("cand_vis_1").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andReturn();
        List<Long> activeIds = extractIds(objectMapper.readTree(publicActive.getResponse().getContentAsString()));
        assertThat(activeIds).contains(pubJobId);
        assertThat(activeIds).doesNotContain(draftJobId, closedJobId, expJobId);

        // Candidate cannot view DRAFT, CLOSED, or EXPIRED job detail (404)
        mockMvc.perform(get("/api/jobs/" + draftJobId).with(user("cand_vis_1").roles("CANDIDATE")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/jobs/" + closedJobId).with(user("cand_vis_1").roles("CANDIDATE")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/jobs/" + expJobId).with(user("cand_vis_1").roles("CANDIDATE")))
                .andExpect(status().isNotFound());

        // Candidate cannot apply to DRAFT, CLOSED, or EXPIRED vacancies (rejected with 400/404)
        for (long blockedJobId : List.of(draftJobId, closedJobId, expJobId)) {
            mockMvc.perform(post("/api/applications/apply")
                            .with(user("cand_vis_1").roles("CANDIDATE"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(ApplicationApplyRequestDto.builder()
                                    .jobId(blockedJobId)
                                    .coverLetter("Trying to apply")
                                    .build())))
                    .andExpect(status().is4xxClientError());
        }
    }

    // =========================================================================
    // 2. RECRUITER TEAMS, INVITATIONS, ADMIN APPROVAL & SHARED VISIBILITY
    // =========================================================================

    @Test
    @DisplayName("Recruiter team lifecycle: create, invite/duplicate/accept/reject, admin approve/reject, share jobs, remove member")
    void recruiterTeamWorkflowAndSharedVacancies() throws Exception {
        registerAndEnableRecruiter("team_lead_a", "Amina", "Lead");
        long teammateBId = registerAndEnableRecruiter("team_mate_b", "Basir", "Teammate");
        long declinerCId = registerAndEnableRecruiter("team_outsider_c", "Chandan", "Outsider");

        // Recruiter A creates a team -> starts PENDING
        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .with(user("team_lead_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RecruiterTeamRequestDto.builder()
                                .name("Backend Hiring Pod")
                                .description("Java & Platform hiring recruiters")
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.submittedForApproval").value(false))
                .andReturn();
        long teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asLong();

        // Pending team CANNOT share vacancies yet
        mockMvc.perform(post("/api/jobs")
                        .with(user("team_lead_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(JobRequestDto.builder()
                                .title("Premature Team Job")
                                .department("Engineering")
                                .location("Dhaka")
                                .employmentType("Full-Time")
                                .description("Should fail because team is still PENDING")
                                .applicationDeadline(LocalDate.now().plusDays(14))
                                .teamId(teamId)
                                .build())))
                .andExpect(status().isBadRequest());

        // Recruiter A invites Recruiter B
        MvcResult inviteBRes = mockMvc.perform(post("/api/teams/" + teamId + "/invite")
                        .with(user("team_lead_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(TeamInviteRequestDto.builder()
                                .recruiterId(teammateBId)
                                .build())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        long inviteBId = objectMapper.readTree(inviteBRes.getResponse().getContentAsString()).get("id").asLong();

        // Duplicate invitation to Recruiter B is rejected (409 Conflict)
        mockMvc.perform(post("/api/teams/" + teamId + "/invite")
                        .with(user("team_lead_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(TeamInviteRequestDto.builder()
                                .recruiterId(teammateBId)
                                .build())))
                .andExpect(status().isConflict());

        // Recruiter A invites Recruiter C, who REJECTS the invitation
        MvcResult inviteCRes = mockMvc.perform(post("/api/teams/" + teamId + "/invite")
                        .with(user("team_lead_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(TeamInviteRequestDto.builder()
                                .recruiterId(declinerCId)
                                .build())))
                .andExpect(status().isOk())
                .andReturn();
        long inviteCId = objectMapper.readTree(inviteCRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/teams/invitations/" + inviteCId + "/reject")
                        .with(user("team_outsider_c").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // Recruiter B sees pending invite and ACCEPTS
        mockMvc.perform(get("/api/teams/invitations/pending")
                        .with(user("team_mate_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(put("/api/teams/invitations/" + inviteBId + "/accept")
                        .with(user("team_mate_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        // Re-inviting an existing member (Recruiter B) is rejected (409 Conflict)
        mockMvc.perform(post("/api/teams/" + teamId + "/invite")
                        .with(user("team_lead_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(TeamInviteRequestDto.builder()
                                .recruiterId(teammateBId)
                                .build())))
                .andExpect(status().isConflict());

        // Outsider Recruiter C cannot view team details (403 Forbidden)
        mockMvc.perform(get("/api/teams/" + teamId)
                        .with(user("team_outsider_c").roles("RECRUITER")))
                .andExpect(status().isForbidden());

        // Recruiter A submits team for admin approval; Admin rejects first, then A resubmits and Admin approves
        mockMvc.perform(put("/api/teams/" + teamId + "/submit")
                        .with(user("team_lead_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.submittedForApproval").value(true));

        mockMvc.perform(put("/api/admin/teams/" + teamId + "/reject")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        mockMvc.perform(put("/api/teams/" + teamId + "/submit")
                        .with(user("team_lead_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.submittedForApproval").value(true));

        mockMvc.perform(put("/api/admin/teams/" + teamId + "/approve")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // Now Recruiter A creates a team-shared vacancy -> Recruiter B can see & view it; Outsider C cannot
        JsonNode sharedJob = createJobAs("team_lead_a", "Shared Platform Engineer", LocalDate.now().plusDays(15), teamId);
        long sharedJobId = sharedJob.get("id").asLong();
        assertThat(sharedJob.get("teamId").asLong()).isEqualTo(teamId);

        MvcResult recBJobs = mockMvc.perform(get("/api/jobs/manage")
                        .with(user("team_mate_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(recBJobs.getResponse().getContentAsString())))
                .contains(sharedJobId);

        mockMvc.perform(get("/api/jobs/" + sharedJobId)
                        .with(user("team_mate_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(sharedJobId));

        mockMvc.perform(get("/api/jobs/" + sharedJobId)
                        .with(user("team_outsider_c").roles("RECRUITER")))
                .andExpect(status().isForbidden());

        // Removing Recruiter B revokes access to the team-shared vacancy immediately
        mockMvc.perform(delete("/api/teams/" + teamId + "/members/" + teammateBId)
                        .with(user("team_lead_a").roles("RECRUITER")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/jobs/" + sharedJobId)
                        .with(user("team_mate_b").roles("RECRUITER")))
                .andExpect(status().isForbidden());
    }

    // =========================================================================
    // 3. INTERVIEW FORM DROPDOWNS, AUTHORIZATION & DUAL NOTIFICATIONS
    // =========================================================================

    @Test
    @DisplayName("Interview form metadata, team/owner authorization, validation, and dual notifications with isolation")
    void interviewSchedulingAuthorizationAndDualNotifications() throws Exception {
        long recAId = registerAndEnableRecruiter("int_rec_a", "Arif", "Hiring");
        long recBId = registerAndEnableRecruiter("int_rec_b", "Bina", "Teammate");
        long recCId = registerAndEnableRecruiter("int_rec_c", "Chaya", "Outsider");
        long candUserId = registerCandidateWithProfile("int_cand_1", "Danish", "Applicant");
        long otherCandUserId = registerCandidateWithProfile("int_cand_2", "Esha", "OtherCand");

        // Form and approve a team containing Recruiter A and Recruiter B
        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RecruiterTeamRequestDto.builder()
                                .name("Core Interview Panel")
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asLong();

        MvcResult invRes = mockMvc.perform(post("/api/teams/" + teamId + "/invite")
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(TeamInviteRequestDto.builder()
                                .recruiterId(recBId).build())))
                .andExpect(status().isOk())
                .andReturn();
        long invId = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/teams/invitations/" + invId + "/accept")
                        .with(user("int_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/teams/" + teamId + "/submit")
                        .with(user("int_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/teams/" + teamId + "/approve")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());

        // Recruiter A creates a published team job + a draft job + another published job (for mismatch check)
        JsonNode sharedJob = createJobAs("int_rec_a", "Senior Spring Developer", LocalDate.now().plusDays(14), teamId);
        long sharedJobId = sharedJob.get("id").asLong();
        mockMvc.perform(put("/api/jobs/" + sharedJobId + "/publish")
                        .with(user("int_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk());

        JsonNode draftJob = createJobAs("int_rec_a", "Unpublished Draft Role", LocalDate.now().plusDays(14), teamId);
        long draftJobId = draftJob.get("id").asLong();

        JsonNode otherJob = createJobAs("int_rec_a", "QA Automation Lead", LocalDate.now().plusDays(14), teamId);
        long otherJobId = otherJob.get("id").asLong();
        mockMvc.perform(put("/api/jobs/" + otherJobId + "/publish")
                        .with(user("int_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk());

        // Candidate 1 applies to sharedJob
        MvcResult appRes = mockMvc.perform(post("/api/applications/apply")
                        .with(user("int_cand_1").roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationApplyRequestDto.builder()
                                .jobId(sharedJobId)
                                .coverLetter("Excited for this role")
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long appId = objectMapper.readTree(appRes.getResponse().getContentAsString()).get("id").asLong();
        long candProfileId = objectMapper.readTree(appRes.getResponse().getContentAsString()).get("candidateId").asLong();

        // /api/interviews/form for Recruiter A returns ONLY eligible published vacancies, eligible applicants,
        // and authorized interviewers (Recruiter A + approved teammate B, NOT outsider C)
        MvcResult formRes = mockMvc.perform(get("/api/interviews/form")
                        .with(user("int_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentRecruiterId").value(recAId))
                .andReturn();
        JsonNode formJson = objectMapper.readTree(formRes.getResponse().getContentAsString());

        List<Long> formVacancyIds = new ArrayList<>();
        for (JsonNode v : formJson.get("eligibleVacancies")) {
            formVacancyIds.add(v.get("jobId").asLong());
        }
        assertThat(formVacancyIds).contains(sharedJobId, otherJobId);
        assertThat(formVacancyIds).doesNotContain(draftJobId);

        List<Long> formInterviewerIds = extractIds(formJson.get("eligibleInterviewers"));
        assertThat(formInterviewerIds).contains(recAId, recBId);
        assertThat(formInterviewerIds).doesNotContain(recCId);

        List<Long> formAppIds = new ArrayList<>();
        for (JsonNode c : formJson.get("eligibleCandidates")) {
            formAppIds.add(c.get("applicationId").asLong());
        }
        assertThat(formAppIds).contains(appId);

        LocalDateTime slot = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0).withSecond(0).withNano(0);

        // Unauthorized recruiter C CANNOT schedule an interview for Recruiter A's team vacancy (403)
        mockMvc.perform(post("/api/interviews")
                        .with(user("int_rec_c").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .jobId(sharedJobId)
                                .candidateId(candProfileId)
                                .interviewerId(recCId)
                                .scheduledAt(slot)
                                .durationMinutes(60)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/unauthorized")
                                .build())))
                .andExpect(status().isForbidden());

        // Candidate-vacancy mismatch (tampered jobId) is rejected (400)
        mockMvc.perform(post("/api/interviews")
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .jobId(otherJobId)
                                .candidateId(candProfileId)
                                .interviewerId(recBId)
                                .scheduledAt(slot)
                                .durationMinutes(60)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/mismatch")
                                .build())))
                .andExpect(status().isBadRequest());

        // Assigning outsider Recruiter C as interviewer is rejected (403)
        mockMvc.perform(post("/api/interviews")
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .jobId(sharedJobId)
                                .candidateId(candProfileId)
                                .interviewerId(recCId)
                                .scheduledAt(slot)
                                .durationMinutes(60)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/bad-interviewer")
                                .build())))
                .andExpect(status().isForbidden());

        // Approved teammate Recruiter B schedules interview assigning Recruiter B as interviewer -> succeeds (201)
        MvcResult scheduledRes = mockMvc.perform(post("/api/interviews")
                        .with(user("int_rec_b").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .jobId(sharedJobId)
                                .candidateId(candProfileId)
                                .interviewerId(recBId)
                                .scheduledAt(slot)
                                .durationMinutes(60)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/valid-slot")
                                .build())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andReturn();
        long interviewId = objectMapper.readTree(scheduledRes.getResponse().getContentAsString()).get("id").asLong();

        // Overlapping interview for Recruiter B at same time slot is rejected (400)
        mockMvc.perform(post("/api/interviews")
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .interviewerId(recBId)
                                .scheduledAt(slot.plusMinutes(30))
                                .durationMinutes(45)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/overlap")
                                .build())))
                .andExpect(status().isBadRequest());

        // BOTH candidate AND assigned interviewer (Recruiter B) received INTERVIEW_SCHEDULED with interviewId
        MvcResult candNotifs1 = mockMvc.perform(get("/api/notifications")
                        .with(user("int_cand_1").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("INTERVIEW_SCHEDULED"))
                .andExpect(jsonPath("$[0].interviewId").value(interviewId))
                .andExpect(jsonPath("$[0].recipientId").value(candUserId))
                .andReturn();
        long candNotifId = objectMapper.readTree(candNotifs1.getResponse().getContentAsString()).get(0).get("id").asLong();

        // Recruiter B has the earlier team-invitation notification PLUS the new INTERVIEW_SCHEDULED notification
        mockMvc.perform(get("/api/notifications")
                        .with(user("int_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].type").value("INTERVIEW_SCHEDULED"))
                .andExpect(jsonPath("$[0].interviewId").value(interviewId))
                .andExpect(jsonPath("$[0].recipientId").value(recBId));

        // Unrelated candidate CANNOT mark Candidate 1's notification as read (403 Forbidden) and sees 0 notifications
        mockMvc.perform(put("/api/notifications/" + candNotifId + "/read")
                        .with(user("int_cand_2").roles("CANDIDATE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/notifications")
                        .with(user("int_cand_2").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(otherCandUserId).isNotEqualTo(candUserId);

        // Reschedule interview -> BOTH candidate and assigned interviewer receive INTERVIEW_RESCHEDULED
        mockMvc.perform(put("/api/interviews/" + interviewId)
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .interviewerId(recBId)
                                .scheduledAt(slot.plusHours(3))
                                .durationMinutes(60)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/rescheduled")
                                .build())))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/notifications")
                        .with(user("int_cand_1").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].type").value("INTERVIEW_RESCHEDULED"))
                .andExpect(jsonPath("$[0].interviewId").value(interviewId));
        mockMvc.perform(get("/api/notifications")
                        .with(user("int_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].type").value("INTERVIEW_RESCHEDULED"))
                .andExpect(jsonPath("$[0].interviewId").value(interviewId));

        // Cancel interview -> BOTH candidate and assigned interviewer receive INTERVIEW_CANCELLED
        mockMvc.perform(put("/api/interviews/" + interviewId + "/cancel")
                        .with(user("int_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/notifications")
                        .with(user("int_cand_1").roles("CANDIDATE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].type").value("INTERVIEW_CANCELLED"))
                .andExpect(jsonPath("$[0].interviewId").value(interviewId));
        mockMvc.perform(get("/api/notifications")
                        .with(user("int_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].type").value("INTERVIEW_CANCELLED"))
                .andExpect(jsonPath("$[0].interviewId").value(interviewId));

        // Closing the vacancy prevents any new interview scheduling for it (400 Bad Request)
        mockMvc.perform(put("/api/jobs/" + sharedJobId + "/close")
                        .with(user("int_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/interviews")
                        .with(user("int_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .interviewerId(recAId)
                                .scheduledAt(slot.plusDays(1))
                                .durationMinutes(45)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/closed-vacancy")
                                .build())))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Newly joined recruiter on an approved team immediately sees team-assigned jobs, applications, interviews, and rankings")
    void newlyJoinedTeamMemberSeesTeamAssignedResources() throws Exception {
        long recAId = registerAndEnableRecruiter("late_rec_a", "Tariq", "Lead");
        long recBId = registerAndEnableRecruiter("late_rec_b", "Uma", "Joiner");
        registerCandidateWithProfile("late_cand_1", "Farhan", "Dev");

        // Recruiter A creates & publishes a private vacancy, receives an application, and schedules an interview
        JsonNode jobNode = createJobAs("late_rec_a", "Team Shared Architect", LocalDate.now().plusDays(12), null);
        long jobId = jobNode.get("id").asLong();
        mockMvc.perform(put("/api/jobs/" + jobId + "/publish")
                        .with(user("late_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk());

        MvcResult appRes = mockMvc.perform(post("/api/applications/apply")
                        .with(user("late_cand_1").roles("CANDIDATE"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ApplicationApplyRequestDto.builder()
                                .jobId(jobId)
                                .coverLetter("Looking forward to joining")
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long appId = objectMapper.readTree(appRes.getResponse().getContentAsString()).get("id").asLong();

        LocalDateTime slot = LocalDateTime.now().plusDays(3).withHour(15).withMinute(0).withSecond(0).withNano(0);
        MvcResult interviewRes = mockMvc.perform(post("/api/interviews")
                        .with(user("late_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(InterviewRequestDto.builder()
                                .applicationId(appId)
                                .interviewerId(recAId)
                                .scheduledAt(slot)
                                .durationMinutes(45)
                                .mode(InterviewMode.ONLINE)
                                .meetingLink("https://meet.hiretrack.test/team-shared")
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long interviewId = objectMapper.readTree(interviewRes.getResponse().getContentAsString()).get("id").asLong();

        // Recruiter A creates team, submits, Admin approves, and A shares the existing job via PUT /api/jobs/{id}/team
        MvcResult teamRes = mockMvc.perform(post("/api/teams")
                        .with(user("late_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(RecruiterTeamRequestDto.builder()
                                .name("Architecture Hiring Team")
                                .build())))
                .andExpect(status().isCreated())
                .andReturn();
        long teamId = objectMapper.readTree(teamRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/teams/" + teamId + "/submit").with(user("late_rec_a").roles("RECRUITER")))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/admin/teams/" + teamId + "/approve").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/jobs/" + jobId + "/team")
                        .with(user("late_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teamId\":" + teamId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teamId").value(teamId))
                .andExpect(jsonPath("$.teamName").value("Architecture Hiring Team"));

        // Before joining, Recruiter B sees none of the team's resources
        MvcResult beforeJobs = mockMvc.perform(get("/api/jobs/manage").with(user("late_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(beforeJobs.getResponse().getContentAsString()))).doesNotContain(jobId);

        // Recruiter A invites Recruiter B -> Recruiter B accepts
        MvcResult invRes = mockMvc.perform(post("/api/teams/" + teamId + "/invite")
                        .with(user("late_rec_a").roles("RECRUITER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(TeamInviteRequestDto.builder()
                                .recruiterId(recBId).build())))
                .andExpect(status().isOk())
                .andReturn();
        long invId = objectMapper.readTree(invRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/teams/invitations/" + invId + "/accept")
                        .with(user("late_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"));

        // Immediately after accepting, Recruiter B sees the team's job, application, interview, form options, and ranking job
        MvcResult afterJobs = mockMvc.perform(get("/api/jobs/manage").with(user("late_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(afterJobs.getResponse().getContentAsString()))).contains(jobId);

        MvcResult afterApps = mockMvc.perform(get("/api/applications").with(user("late_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(afterApps.getResponse().getContentAsString()))).contains(appId);

        MvcResult afterInterviews = mockMvc.perform(get("/api/interviews").with(user("late_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(afterInterviews.getResponse().getContentAsString()))).contains(interviewId);

        MvcResult afterRankJobs = mockMvc.perform(get("/api/rankings/jobs").with(user("late_rec_b").roles("RECRUITER")))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(extractIds(objectMapper.readTree(afterRankJobs.getResponse().getContentAsString()))).contains(jobId);
    }
}
