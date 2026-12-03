package com.rms.service;

import com.rms.dto.*;
import com.rms.entity.*;
import com.rms.repository.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Task 6 end-to-end verification across the complete HireTrack recruitment workflow:
 * Job creation (Member 1) -> Candidate applications (Member 2) -> Interview scheduling ->
 * Evaluation feedback -> Candidate ranking -> Final hiring decision & notifications ->
 * Recruitment Analytics Dashboard & true Hiring Funnel (Member 3).
 */
@SpringBootTest
@Transactional
class CompleteRecruitmentWorkflowIntegrationTest {

    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CandidateProfileRepository candidateProfileRepository;
    @Autowired private JobService jobService;
    @Autowired private JobRepository jobRepository;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ApplicationService applicationService;
    @Autowired private InterviewService interviewService;
    @Autowired private InterviewFeedbackService feedbackService;
    @Autowired private RankingService rankingService;
    @Autowired private NotificationService notificationService;
    @Autowired private AnalyticsService analyticsService;

    @Test
    @DisplayName("Complete end-to-end hiring workflow feeds ranking, notifications, and analytics accurately")
    void completeRecruitmentWorkflowEndToEnd() {
        long baselineJobs = analyticsService.getTotalJobs();
        long baselineApps = analyticsService.getTotalApplications();
        long baselineInterviews = analyticsService.getTotalInterviews();
        long baselineHires = analyticsService.getTotalHires();

        Role recruiterRole = roleRepository.findByName(RoleType.ROLE_RECRUITER)
                .orElseGet(() -> roleRepository.save(Role.builder().name(RoleType.ROLE_RECRUITER).build()));
        Role candidateRole = roleRepository.findByName(RoleType.ROLE_CANDIDATE)
                .orElseGet(() -> roleRepository.save(Role.builder().name(RoleType.ROLE_CANDIDATE).build()));

        User recruiter = userRepository.save(User.builder()
                .username("e2e_recruiter")
                .email("e2e_recruiter@hiretrack.com")
                .password("encoded")
                .firstName("Nadia")
                .lastName("Islam")
                .enabled(true)
                .roles(Set.of(recruiterRole))
                .build());

        User aliceUser = userRepository.save(User.builder()
                .username("e2e_alice")
                .email("e2e_alice@hiretrack.com")
                .password("encoded")
                .firstName("Alice")
                .lastName("Rahman")
                .enabled(true)
                .roles(Set.of(candidateRole))
                .build());

        User bobUser = userRepository.save(User.builder()
                .username("e2e_bob")
                .email("e2e_bob@hiretrack.com")
                .password("encoded")
                .firstName("Bob")
                .lastName("Karim")
                .enabled(true)
                .roles(Set.of(candidateRole))
                .build());

        User charlieUser = userRepository.save(User.builder()
                .username("e2e_charlie")
                .email("e2e_charlie@hiretrack.com")
                .password("encoded")
                .firstName("Charlie")
                .lastName("Das")
                .enabled(true)
                .roles(Set.of(candidateRole))
                .build());

        CandidateProfile aliceProfile = candidateProfileRepository.save(CandidateProfile.builder().user(aliceUser).headline("Java Dev").build());
        CandidateProfile bobProfile = candidateProfileRepository.save(CandidateProfile.builder().user(bobUser).headline("Spring Dev").build());
        CandidateProfile charlieProfile = candidateProfileRepository.save(CandidateProfile.builder().user(charlieUser).headline("Junior Dev").build());

        // 1. Member 1: Create two jobs
        JobResponseDto backendJobDto = jobService.createJob(JobRequestDto.builder()
                .title("E2E Backend Engineer")
                .department("Engineering")
                .location("Dhaka")
                .employmentType("Full-Time")
                .description("Build Spring Boot APIs.")
                .build());
        jobService.createJob(JobRequestDto.builder()
                .title("E2E DevOps Engineer")
                .department("Infrastructure")
                .location("Remote")
                .employmentType("Full-Time")
                .description("Manage CI/CD pipelines.")
                .build());

        Job backendJob = jobRepository.findById(backendJobDto.getId()).orElseThrow();

        // 2. Member 2: Three candidates apply for Backend Engineer (Alice, Bob, Charlie)
        Application aliceApp = applicationRepository.save(Application.builder()
                .candidateProfile(aliceProfile).job(backendJob).status(ApplicationStatus.SUBMITTED).build());
        Application bobApp = applicationRepository.save(Application.builder()
                .candidateProfile(bobProfile).job(backendJob).status(ApplicationStatus.SUBMITTED).build());
        applicationRepository.save(Application.builder()
                .candidateProfile(charlieProfile).job(backendJob).status(ApplicationStatus.SUBMITTED).build());

        // 3. Member 3: Schedule interviews for Alice and Bob (Charlie stays unscored)
        LocalDateTime slot1 = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
        InterviewResponseDto aliceInterview = interviewService.scheduleInterview(InterviewRequestDto.builder()
                .applicationId(aliceApp.getId())
                .interviewerId(recruiter.getId())
                .scheduledAt(slot1)
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/alice")
                .build());

        InterviewResponseDto bobInterview = interviewService.scheduleInterview(InterviewRequestDto.builder()
                .applicationId(bobApp.getId())
                .interviewerId(recruiter.getId())
                .scheduledAt(slot1.plusHours(2))
                .durationMinutes(60)
                .mode(InterviewMode.ONSITE)
                .location("Room 302")
                .build());

        // 4. Member 3: Submit evaluation feedback (marks both interviews COMPLETED)
        // Alice: (96 + 88) / 2 = 92.0 (HIRE), Bob: (78 + 82) / 2 = 80.0 (HOLD)
        InterviewFeedbackResponseDto aliceFb = feedbackService.submitFeedback(InterviewFeedbackRequestDto.builder()
                .interviewId(aliceInterview.getId())
                .technicalScore(96.0)
                .communicationScore(88.0)
                .comments("Excellent system design and clarity.")
                .recommendation(Recommendation.HIRE)
                .build());
        InterviewFeedbackResponseDto bobFb = feedbackService.submitFeedback(InterviewFeedbackRequestDto.builder()
                .interviewId(bobInterview.getId())
                .technicalScore(78.0)
                .communicationScore(82.0)
                .comments("Solid fundamentals.")
                .recommendation(Recommendation.HOLD)
                .build());

        assertThat(aliceFb.getOverallScore()).isEqualTo(92.0);
        assertThat(bobFb.getOverallScore()).isEqualTo(80.0);

        // 5. Member 3: Verify candidate ranking (Alice #1, Bob #2; Charlie separated as unscored)
        JobRankingResponseDto ranking = rankingService.getJobRanking(backendJob.getId());
        assertThat(ranking.getRankedCount()).isEqualTo(2);
        assertThat(ranking.getUnscoredCount()).isEqualTo(1);
        assertThat(ranking.getRankedCandidates().get(0).getCandidateName()).isEqualTo("Alice Rahman");
        assertThat(ranking.getRankedCandidates().get(0).getRank()).isEqualTo(1);
        assertThat(ranking.getRankedCandidates().get(0).getAverageScore()).isEqualTo(92.0);
        assertThat(ranking.getRankedCandidates().get(1).getCandidateName()).isEqualTo("Bob Karim");
        assertThat(ranking.getRankedCandidates().get(1).getRank()).isEqualTo(2);
        assertThat(ranking.getUnscoredCandidates().get(0).getCandidateName()).isEqualTo("Charlie Das");
        assertThat(ranking.getUnscoredCandidates().get(0).getAverageScore()).isNull();

        // 6. Member 2 + Member 3: Final decisions trigger notifications
        applicationService.updateApplicationStatus(aliceApp.getId(), ApplicationStatusUpdateRequestDto.builder()
                .status(ApplicationStatus.HIRED).recruiterNotes("Offer accepted").build());
        applicationService.updateApplicationStatus(bobApp.getId(), ApplicationStatusUpdateRequestDto.builder()
                .status(ApplicationStatus.REJECTED).recruiterNotes("Selected top-ranked candidate").build());

        assertThat(notificationService.getNotificationsForUser(aliceUser.getId()))
                .extracting(NotificationResponseDto::getType)
                .containsExactlyInAnyOrder(NotificationType.INTERVIEW_SCHEDULED, NotificationType.APPLICATION_STATUS_CHANGED);
        assertThat(notificationService.getNotificationsForUser(bobUser.getId()))
                .extracting(NotificationResponseDto::getType)
                .containsExactlyInAnyOrder(NotificationType.INTERVIEW_SCHEDULED, NotificationType.APPLICATION_STATUS_CHANGED);
        assertThat(notificationService.getNotificationsForUser(charlieUser.getId())).isEmpty();

        // 7. Member 3: Verify Analytics Dashboard & True Hiring Funnel
        AnalyticsDashboardDto dashboard = analyticsService.getDashboardAnalytics();

        assertThat(dashboard.getTotalJobs()).isEqualTo(baselineJobs + 2);
        assertThat(dashboard.getTotalApplications()).isEqualTo(baselineApps + 3);
        assertThat(dashboard.getTotalInterviews()).isEqualTo(baselineInterviews + 2);
        assertThat(dashboard.getTotalHires()).isEqualTo(baselineHires + 1);
        assertThat(dashboard.getAverageInterviewScore()).isNotNull();
        assertThat(dashboard.getApplicationsPerJob())
                .anySatisfy(row -> {
                    assertThat(row.getJobId()).isEqualTo(backendJob.getId());
                    assertThat(row.getApplicationCount()).isEqualTo(3L);
                });

        // True hiring funnel must remain strictly monotonic: Applied >= Shortlisted >= Interview >= Selected
        List<HiringFunnelStageDto> stages = dashboard.getHiringFunnelReport().getStages();
        assertThat(stages).hasSize(4);
        assertThat(stages.get(0).getReachedCount()).isGreaterThanOrEqualTo(stages.get(1).getReachedCount());
        assertThat(stages.get(1).getReachedCount()).isGreaterThanOrEqualTo(stages.get(2).getReachedCount());
        assertThat(stages.get(2).getReachedCount()).isGreaterThanOrEqualTo(stages.get(3).getReachedCount());
        // Both Alice (HIRED) and Bob (REJECTED after interview) reached Interview stage (>= 2)
        assertThat(stages.get(2).getReachedCount()).isGreaterThanOrEqualTo(2L);
        assertThat(stages.get(3).getReachedCount()).isEqualTo(baselineHires + 1);

        // Sanity check: week window does not throw
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        assertThat(monday.getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(dashboard.getInterviewsThisWeek()).isGreaterThanOrEqualTo(0L);
    }
}
