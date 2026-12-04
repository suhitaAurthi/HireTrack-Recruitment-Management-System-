package com.rms.service;

import com.rms.dto.ApplicationStatusUpdateRequestDto;
import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.dto.NotificationResponseDto;
import com.rms.entity.*;
import com.rms.repository.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end integration test verifying Member 2 (Application / CandidateProfile / User)
 * and Member 3 (Interview / Notification) coordination against the real JPA schema:
 * 1. The correct candidate receives notifications (other candidates receive none).
 * 2. Application status changes trigger the right notifications only on real events.
 * 3. CandidateProfile IDs and User IDs are never confused even when they differ numerically.
 * 4. The application and interview workflows complete cleanly with persisted notifications.
 */
@SpringBootTest
@Transactional
class NotificationWorkflowIntegrationTest {

    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CandidateProfileRepository candidateProfileRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ApplicationService applicationService;
    @Autowired private InterviewService interviewService;
    @Autowired private NotificationService notificationService;

    @Test
    @DisplayName("End-to-end Member 2 + Member 3 workflow: User ID vs CandidateProfile ID, correct recipient, and exact status triggers")
    void endToEndNotificationIntegrationWithApplicationsAndInterviews() {
        Role recruiterRole = roleRepository.findByName(RoleType.ROLE_RECRUITER)
                .orElseGet(() -> roleRepository.save(Role.builder().name(RoleType.ROLE_RECRUITER).build()));
        Role candidateRole = roleRepository.findByName(RoleType.ROLE_CANDIDATE)
                .orElseGet(() -> roleRepository.save(Role.builder().name(RoleType.ROLE_CANDIDATE).build()));

        // Create a recruiter FIRST so candidate User IDs and CandidateProfile IDs are guaranteed to differ.
        User recruiter = userRepository.save(User.builder()
                .username("int_recruiter_1")
                .email("int_recruiter_1@hiretrack.com")
                .password("encoded")
                .firstName("Rita")
                .lastName("Recruiter")
                .enabled(true)
                .roles(Set.of(recruiterRole))
                .build());

        User candidateUserA = userRepository.save(User.builder()
                .username("int_cand_a")
                .email("int_cand_a@hiretrack.com")
                .password("encoded")
                .firstName("Alice")
                .lastName("Applicant")
                .enabled(true)
                .roles(Set.of(candidateRole))
                .build());

        User candidateUserB = userRepository.save(User.builder()
                .username("int_cand_b")
                .email("int_cand_b@hiretrack.com")
                .password("encoded")
                .firstName("Bob")
                .lastName("Bystander")
                .enabled(true)
                .roles(Set.of(candidateRole))
                .build());

        CandidateProfile profileA = candidateProfileRepository.save(CandidateProfile.builder()
                .user(candidateUserA)
                .headline("Java Developer")
                .build());

        CandidateProfile profileB = candidateProfileRepository.save(CandidateProfile.builder()
                .user(candidateUserB)
                .headline("Frontend Developer")
                .build());

        // Confirm User ID and CandidateProfile ID are distinct so any ID mix-up would immediately fail.
        assertThat(candidateUserA.getId()).isNotEqualTo(profileA.getId());

        Job job = jobRepository.save(Job.builder()
                .title("Platform Engineer")
                .department("Engineering")
                .location("Remote")
                .employmentType("Full-Time")
                .description("Build scalable backend services.")
                .active(true)
                .published(true)
                .status(JobStatus.PUBLISHED)
                .createdBy(recruiter)
                .build());

        Application appA = applicationRepository.save(Application.builder()
                .candidateProfile(profileA)
                .job(job)
                .status(ApplicationStatus.SUBMITTED)
                .build());

        applicationRepository.save(Application.builder()
                .candidateProfile(profileB)
                .job(job)
                .status(ApplicationStatus.SUBMITTED)
                .build());

        // 1. Intermediate status update (SHORTLISTED) does NOT create a final-decision notification.
        applicationService.updateApplicationStatus(appA.getId(), ApplicationStatusUpdateRequestDto.builder()
                .status(ApplicationStatus.SHORTLISTED)
                .recruiterNotes("Good profile")
                .build());
        assertThat(notificationService.getNotificationsForUser(candidateUserA.getId())).isEmpty();

        // 2. Schedule interview -> Candidate A receives INTERVIEW_SCHEDULED notification.
        LocalDateTime slot1 = LocalDateTime.now().plusDays(2).withHour(11).withMinute(0).withSecond(0).withNano(0);
        InterviewResponseDto scheduled = interviewService.scheduleInterview(InterviewRequestDto.builder()
                .applicationId(appA.getId())
                .interviewerId(recruiter.getId())
                .scheduledAt(slot1)
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/room-1")
                .build());

        // 3. Reschedule interview -> Candidate A receives INTERVIEW_RESCHEDULED notification.
        interviewService.updateInterview(scheduled.getId(), InterviewRequestDto.builder()
                .interviewerId(recruiter.getId())
                .scheduledAt(slot1.plusHours(3))
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/room-1")
                .build());

        // 4. Cancel interview -> Candidate A receives INTERVIEW_CANCELLED notification.
        interviewService.cancelInterview(scheduled.getId());

        // 5. Final decision (HIRED) -> Candidate A receives APPLICATION_STATUS_CHANGED notification.
        applicationService.updateApplicationStatus(appA.getId(), ApplicationStatusUpdateRequestDto.builder()
                .status(ApplicationStatus.HIRED)
                .recruiterNotes("Offer extended")
                .build());

        // Verify Candidate A's User ID received all 4 expected notifications in unread state.
        List<NotificationResponseDto> aNotifications = notificationService.getNotificationsForUser(candidateUserA.getId());
        assertThat(aNotifications).hasSize(4);
        assertThat(aNotifications)
                .extracting(NotificationResponseDto::getType)
                .containsExactlyInAnyOrder(
                        NotificationType.INTERVIEW_SCHEDULED,
                        NotificationType.INTERVIEW_RESCHEDULED,
                        NotificationType.INTERVIEW_CANCELLED,
                        NotificationType.APPLICATION_STATUS_CHANGED
                );
        assertThat(aNotifications).allMatch(n -> n.getRecipientId().equals(candidateUserA.getId()));
        assertThat(notificationService.getUnreadCount(candidateUserA.getId())).isEqualTo(4L);

        // Verify assigned recruiter received the 3 interview lifecycle notifications (with interviewId)
        List<NotificationResponseDto> recruiterNotifs = notificationService.getNotificationsForUser(recruiter.getId());
        assertThat(recruiterNotifs).hasSize(3);
        assertThat(recruiterNotifs)
                .extracting(NotificationResponseDto::getType)
                .containsExactlyInAnyOrder(
                        NotificationType.INTERVIEW_SCHEDULED,
                        NotificationType.INTERVIEW_RESCHEDULED,
                        NotificationType.INTERVIEW_CANCELLED
                );
        assertThat(recruiterNotifs).allMatch(n -> n.getInterviewId() != null);

        // Verify Candidate B (unrelated applicant) received ZERO notifications (no misrouting or ID confusion).
        assertThat(notificationService.getNotificationsForUser(candidateUserB.getId())).isEmpty();

        // Mark all as read for Candidate A and verify unread count drops to 0.
        int marked = notificationService.markAllAsRead(candidateUserA.getId());
        assertThat(marked).isEqualTo(4);
        assertThat(notificationService.getUnreadCount(candidateUserA.getId())).isZero();
    }
}
