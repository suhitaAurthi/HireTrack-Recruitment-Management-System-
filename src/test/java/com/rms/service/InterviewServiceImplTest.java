package com.rms.service;

import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewRepository;
import com.rms.repository.UserRepository;
import com.rms.service.impl.InterviewServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InterviewServiceImplTest {

    @Mock private InterviewRepository interviewRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private UserRepository userRepository;
    @Mock private NotificationService notificationService;

    @InjectMocks private InterviewServiceImpl interviewService;

    private Application application;
    private User recruiter;
    private LocalDateTime tomorrow10am;

    @BeforeEach
    void setUp() {
        User candidateUser = User.builder().id(1L).username("cand").email("cand@test.com").firstName("Ana").build();
        CandidateProfile profile = CandidateProfile.builder().id(10L).user(candidateUser).build();
        Job job = Job.builder().id(20L).title("Java Developer").build();
        application = Application.builder().id(30L).candidateProfile(profile).job(job)
                .status(ApplicationStatus.SHORTLISTED).build();

        Role recruiterRole = Role.builder().id(2L).name(RoleType.ROLE_RECRUITER).build();
        recruiter = User.builder().id(2L).username("rec").firstName("Rita").lastName("Khan")
                .roles(Set.of(recruiterRole)).build();

        tomorrow10am = LocalDateTime.now().plusDays(1).withHour(10).withMinute(0).withSecond(0).withNano(0);
    }

    private InterviewRequestDto onlineRequest() {
        return InterviewRequestDto.builder()
                .applicationId(30L).interviewerId(2L).scheduledAt(tomorrow10am).durationMinutes(60)
                .mode(InterviewMode.ONLINE).meetingLink("https://meet.example.com/abc").build();
    }

    private Interview existingInterview(Long id, LocalDateTime start, int minutes, InterviewStatus status) {
        return Interview.builder().id(id).application(application).interviewer(recruiter)
                .scheduledAt(start).durationMinutes(minutes).mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.example.com/old").status(status).build();
    }

    private void stubValidApplicationAndInterviewer() {
        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
    }

    private void stubExistingScheduled(Interview... interviews) {
        when(interviewRepository.findByInterviewerIdAndStatusAndScheduledAtBetween(
                eq(2L), eq(InterviewStatus.SCHEDULED), any(), any())).thenReturn(List.of(interviews));
    }

    private void stubSaveReturnsArgument() {
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> {
            Interview i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(100L);
            }
            return i;
        });
    }

    // ------------------------------------------------------------------ happy path

    @Test
    void scheduleInterview_savesInterviewAndMarksApplicationInterviewScheduled() {
        stubValidApplicationAndInterviewer();
        stubExistingScheduled();
        stubSaveReturnsArgument();

        InterviewResponseDto result = interviewService.scheduleInterview(onlineRequest());

        assertThat(result.getId()).isEqualTo(100L);
        assertThat(result.getStatus()).isEqualTo(InterviewStatus.SCHEDULED);
        assertThat(result.getEndsAt()).isEqualTo(tomorrow10am.plusMinutes(60));
        assertThat(result.getCandidateFullName()).isEqualTo("Ana");
        assertThat(result.getInterviewerFullName()).isEqualTo("Rita Khan");
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.INTERVIEW_SCHEDULED);
        verify(applicationRepository).save(application);
    }

    @Test
    void scheduleInterview_defaultsDurationTo60Minutes() {
        stubValidApplicationAndInterviewer();
        stubExistingScheduled();
        stubSaveReturnsArgument();
        InterviewRequestDto request = onlineRequest();
        request.setDurationMinutes(null);

        InterviewResponseDto result = interviewService.scheduleInterview(request);

        assertThat(result.getDurationMinutes()).isEqualTo(60);
    }

    // ------------------------------------------------------- Rule 1: future date

    @Nested
    class Rule1FutureDate {
        @Test
        void rejectsPastDate() {
            stubValidApplicationAndInterviewer();
            InterviewRequestDto request = onlineRequest();
            request.setScheduledAt(LocalDateTime.now().minusHours(1));

            assertThatThrownBy(() -> interviewService.scheduleInterview(request))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("future");
            verify(interviewRepository, never()).save(any());
        }
    }

    // ------------------------------------------------- Rule 2: overlap checking

    @Nested
    class Rule2DoubleBooking {
        @Test
        void rejectsOverlap_existingStartsDuringProposed() {
            // proposed 10:00-11:00, existing 10:30-11:30
            stubValidApplicationAndInterviewer();
            stubExistingScheduled(existingInterview(99L, tomorrow10am.plusMinutes(30), 60, InterviewStatus.SCHEDULED));

            assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("already booked");
        }

        @Test
        void rejectsOverlap_longExistingInterviewStartedEarlier() {
            // proposed 10:00-11:00, existing 08:00-12:00 (4 hours)
            stubValidApplicationAndInterviewer();
            stubExistingScheduled(existingInterview(99L, tomorrow10am.minusHours(2), 240, InterviewStatus.SCHEDULED));

            assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("already booked");
        }

        @Test
        void allowsBackToBackInterviews() {
            // proposed 10:00-11:00, existing 09:00-10:00 ends exactly when the new one starts
            stubValidApplicationAndInterviewer();
            stubExistingScheduled(existingInterview(99L, tomorrow10am.minusHours(1), 60, InterviewStatus.SCHEDULED));
            stubSaveReturnsArgument();

            assertThat(interviewService.scheduleInterview(onlineRequest()).getStatus())
                    .isEqualTo(InterviewStatus.SCHEDULED);
        }

        @Test
        void searchWindowCoversLongestPossibleInterview() {
            stubValidApplicationAndInterviewer();
            stubExistingScheduled();
            stubSaveReturnsArgument();

            interviewService.scheduleInterview(onlineRequest());

            verify(interviewRepository).findByInterviewerIdAndStatusAndScheduledAtBetween(
                    eq(2L), eq(InterviewStatus.SCHEDULED),
                    eq(tomorrow10am.minusMinutes(Interview.MAX_DURATION_MINUTES)),
                    eq(tomorrow10am.plusMinutes(60).minusNanos(1)));
        }

        @Test
        void updateIgnoresItselfWhenCheckingOverlap() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
            stubExistingScheduled(existing);
            stubSaveReturnsArgument();

            InterviewRequestDto request = onlineRequest();
            request.setScheduledAt(tomorrow10am.plusMinutes(15));
            InterviewResponseDto result = interviewService.updateInterview(100L, request);

            assertThat(result.getScheduledAt()).isEqualTo(tomorrow10am.plusMinutes(15));
            assertThat(result.getMeetingLink()).isEqualTo("https://meet.example.com/abc");
        }
    }

    // ------------------------------------------------- Rule 3: required fields

    @Nested
    class Rule3RequiredFields {
        @Test
        void rejectsMissingApplicationId() {
            InterviewRequestDto request = onlineRequest();
            request.setApplicationId(null);

            assertThatThrownBy(() -> interviewService.scheduleInterview(request))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("Application ID");
        }

        @Test
        void rejectsMissingInterviewer() {
            InterviewRequestDto request = onlineRequest();
            request.setInterviewerId(null);

            assertThatThrownBy(() -> interviewService.scheduleInterview(request))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("Interviewer ID");
        }

        @Test
        void rejectsMissingDateAndMode() {
            InterviewRequestDto noDate = onlineRequest();
            noDate.setScheduledAt(null);
            InterviewRequestDto noMode = onlineRequest();
            noMode.setMode(null);

            assertThatThrownBy(() -> interviewService.scheduleInterview(noDate))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("date");
            assertThatThrownBy(() -> interviewService.scheduleInterview(noMode))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("mode");
        }

        @Test
        void onlineRequiresValidMeetingLink() {
            stubValidApplicationAndInterviewer();
            InterviewRequestDto blank = onlineRequest();
            blank.setMeetingLink("   ");
            InterviewRequestDto invalid = onlineRequest();
            invalid.setMeetingLink("meet.example.com");

            assertThatThrownBy(() -> interviewService.scheduleInterview(blank))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("meeting link");
            assertThatThrownBy(() -> interviewService.scheduleInterview(invalid))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("http");
        }

        @Test
        void onsiteRequiresLocation() {
            stubValidApplicationAndInterviewer();
            InterviewRequestDto request = onlineRequest();
            request.setMode(InterviewMode.ONSITE);
            request.setLocation("");

            assertThatThrownBy(() -> interviewService.scheduleInterview(request))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("location");
        }

        @Test
        void rejectsDurationOutsideRange() {
            stubValidApplicationAndInterviewer();
            InterviewRequestDto tooShort = onlineRequest();
            tooShort.setDurationMinutes(5);

            assertThatThrownBy(() -> interviewService.scheduleInterview(tooShort))
                    .isInstanceOf(InvalidRequestException.class).hasMessageContaining("duration");
        }

        @Test
        void rejectsCandidateAsInterviewer() {
            User candidateOnly = User.builder().id(2L).username("cand2")
                    .roles(Set.of(Role.builder().name(RoleType.ROLE_CANDIDATE).build())).build();
            when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
            when(userRepository.findById(2L)).thenReturn(Optional.of(candidateOnly));

            assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("cannot conduct interviews");
        }
    }

    // ------------------------------------------ Rule 4: cancelled is not active

    @Nested
    class Rule4CancelledNotActive {
        @Test
        void overlapQueryOnlyLooksAtScheduledInterviews() {
            stubValidApplicationAndInterviewer();
            stubExistingScheduled();
            stubSaveReturnsArgument();

            interviewService.scheduleInterview(onlineRequest());

            verify(interviewRepository).findByInterviewerIdAndStatusAndScheduledAtBetween(
                    eq(2L), eq(InterviewStatus.SCHEDULED), any(), any());
        }

        @Test
        void cancelSetsCancelled_andCannotCancelOrUpdateAgain() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            stubSaveReturnsArgument();

            assertThat(interviewService.cancelInterview(100L).getStatus()).isEqualTo(InterviewStatus.CANCELLED);
            assertThatThrownBy(() -> interviewService.cancelInterview(100L))
                    .isInstanceOf(InvalidRequestException.class);
            assertThatThrownBy(() -> interviewService.updateInterview(100L, onlineRequest()))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("Only scheduled interviews can be updated");
        }

        @Test
        void cancellingLastActiveInterviewRevertsApplicationToShortlisted() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            when(interviewRepository.existsByApplicationIdAndStatusAndIdNot(30L, InterviewStatus.SCHEDULED, 100L))
                    .thenReturn(false);
            stubSaveReturnsArgument();

            interviewService.cancelInterview(100L);

            assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SHORTLISTED);
        }

        @Test
        void cancellingOneOfTwoRoundsKeepsApplicationInterviewScheduled() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            when(interviewRepository.existsByApplicationIdAndStatusAndIdNot(30L, InterviewStatus.SCHEDULED, 100L))
                    .thenReturn(true);
            stubSaveReturnsArgument();

            interviewService.cancelInterview(100L);

            assertThat(application.getStatus()).isEqualTo(ApplicationStatus.INTERVIEW_SCHEDULED);
        }

        @Test
        void upcomingOnlyReturnsScheduledInterviews() {
            when(interviewRepository.findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(eq(InterviewStatus.SCHEDULED), any()))
                    .thenReturn(List.of(existingInterview(1L, tomorrow10am, 60, InterviewStatus.SCHEDULED)));

            assertThat(interviewService.getUpcomingInterviews()).hasSize(1);
            verify(interviewRepository).findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(eq(InterviewStatus.SCHEDULED), any());
        }
    }

    // ------------------------------------------------ Rule 5: valid application

    @Nested
    class Rule5ValidApplication {
        @Test
        void rejectsUnknownApplication() {
            when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        void rejectsClosedApplications() {
            for (ApplicationStatus closed : List.of(ApplicationStatus.WITHDRAWN, ApplicationStatus.REJECTED, ApplicationStatus.HIRED)) {
                application.setStatus(closed);
                when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));

                assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                        .isInstanceOf(InvalidRequestException.class)
                        .hasMessageContaining(closed.name());
            }
            verify(interviewRepository, never()).save(any());
        }

        @Test
        void rejectsMovingInterviewToAnotherApplication() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            InterviewRequestDto request = onlineRequest();
            request.setApplicationId(999L);

            assertThatThrownBy(() -> interviewService.updateInterview(100L, request))
                    .isInstanceOf(InvalidRequestException.class)
                    .hasMessageContaining("different application");
        }

        @Test
        void getInterviewsByApplication_throwsWhenApplicationMissing() {
            when(applicationRepository.existsById(30L)).thenReturn(false);

            assertThatThrownBy(() -> interviewService.getInterviewsByApplication(30L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Test
    void getInterviewById_throwsWhenMissing() {
        when(interviewRepository.findById(anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> interviewService.getInterviewById(5L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ----------------------------------------- Notification event integration

    @Nested
    class NotificationIntegration {
        @Test
        void scheduleInterview_notifiesCandidate() {
            stubValidApplicationAndInterviewer();
            stubExistingScheduled();
            stubSaveReturnsArgument();

            interviewService.scheduleInterview(onlineRequest());

            verify(notificationService).createNotification(
                    eq(1L),
                    argThat(msg -> msg.contains("Your interview has been scheduled") && msg.contains("Java Developer")),
                    eq(NotificationType.INTERVIEW_SCHEDULED),
                    eq(100L)
            );
            verify(notificationService).createNotification(
                    eq(2L),
                    argThat(msg -> msg.contains("assigned to interview") && msg.contains("Java Developer")),
                    eq(NotificationType.INTERVIEW_SCHEDULED),
                    eq(100L)
            );
        }

        @Test
        void updateInterview_notifiesCandidateOnlyWhenScheduleChanges() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
            stubExistingScheduled(existing);
            stubSaveReturnsArgument();

            // Updating with identical schedule details should NOT generate a reschedule notification
            InterviewRequestDto sameSchedule = InterviewRequestDto.builder()
                    .interviewerId(2L).scheduledAt(tomorrow10am).durationMinutes(60)
                    .mode(InterviewMode.ONLINE).meetingLink("https://meet.example.com/old").build();
            interviewService.updateInterview(100L, sameSchedule);
            verifyNoInteractions(notificationService);

            // Changing the scheduled time SHOULD generate a reschedule notification for both candidate & interviewer
            InterviewRequestDto rescheduled = InterviewRequestDto.builder()
                    .interviewerId(2L).scheduledAt(tomorrow10am.plusHours(2)).durationMinutes(60)
                    .mode(InterviewMode.ONLINE).meetingLink("https://meet.example.com/old").build();
            interviewService.updateInterview(100L, rescheduled);

            verify(notificationService).createNotification(
                    eq(1L),
                    argThat(msg -> msg.contains("Your interview schedule has changed") && msg.contains("Java Developer")),
                    eq(NotificationType.INTERVIEW_RESCHEDULED),
                    eq(100L)
            );
            verify(notificationService).createNotification(
                    eq(2L),
                    argThat(msg -> msg.contains("Interview schedule updated") && msg.contains("Java Developer")),
                    eq(NotificationType.INTERVIEW_RESCHEDULED),
                    eq(100L)
            );
        }

        @Test
        void cancelInterview_notifiesCandidate() {
            Interview existing = existingInterview(100L, tomorrow10am, 60, InterviewStatus.SCHEDULED);
            when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
            stubSaveReturnsArgument();

            interviewService.cancelInterview(100L);

            verify(notificationService).createNotification(
                    eq(1L),
                    argThat(msg -> msg.contains("Your interview has been cancelled") && msg.contains("Java Developer")),
                    eq(NotificationType.INTERVIEW_CANCELLED),
                    eq(100L)
            );
            verify(notificationService).createNotification(
                    eq(2L),
                    argThat(msg -> msg.contains("has been cancelled") && msg.contains("Java Developer")),
                    eq(NotificationType.INTERVIEW_CANCELLED),
                    eq(100L)
            );
        }

        @Test
        void notificationFailureDoesNotBreakInterviewScheduling() {
            stubValidApplicationAndInterviewer();
            stubExistingScheduled();
            stubSaveReturnsArgument();
            doThrow(new RuntimeException("Notification failure"))
                    .when(notificationService).createNotification(anyLong(), anyString(), any(), any());

            InterviewResponseDto result = interviewService.scheduleInterview(onlineRequest());

            assertThat(result.getId()).isEqualTo(100L);
            assertThat(result.getStatus()).isEqualTo(InterviewStatus.SCHEDULED);
            assertThat(application.getStatus()).isEqualTo(ApplicationStatus.INTERVIEW_SCHEDULED);
            // Must use candidate User ID (1L), never CandidateProfile ID (10L)
            verify(notificationService).createNotification(eq(1L), anyString(), eq(NotificationType.INTERVIEW_SCHEDULED), eq(100L));
        }
    }
}
