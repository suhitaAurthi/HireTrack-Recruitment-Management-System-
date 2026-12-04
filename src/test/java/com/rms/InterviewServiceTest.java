package com.rms;

import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewRepository;
import com.rms.repository.UserRepository;
import com.rms.service.NotificationService;
import com.rms.service.impl.InterviewServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InterviewServiceTest {

    @Mock private InterviewRepository interviewRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private UserRepository userRepository;
    @Mock private NotificationService notificationService;

    @InjectMocks private InterviewServiceImpl interviewService;

    private Application application;
    private User recruiter;
    private LocalDateTime futureSlot;

    @BeforeEach
    void setUp() {
        User candidateUser = User.builder()
                .id(1L).username("alice").email("alice@hiretrack.com")
                .firstName("Alice").lastName("Rahman").build();
        CandidateProfile profile = CandidateProfile.builder().id(10L).user(candidateUser).build();
        Job job = Job.builder().id(20L).title("Backend Engineer").active(true).build();
        application = Application.builder()
                .id(30L).candidateProfile(profile).job(job)
                .status(ApplicationStatus.SHORTLISTED).build();

        recruiter = User.builder()
                .id(2L).username("recruiter1").firstName("Rita").lastName("Khan")
                .enabled(true)
                .roles(Set.of(Role.builder().id(2L).name(RoleType.ROLE_RECRUITER).build()))
                .build();

        futureSlot = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
    }

    @Test
    @DisplayName("Should schedule a valid future interview, update application status, and notify candidate")
    void scheduleInterview_succeedsForValidRequest() {
        InterviewRequestDto request = InterviewRequestDto.builder()
                .applicationId(30L)
                .interviewerId(2L)
                .scheduledAt(futureSlot)
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/room-101")
                .build();

        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
        when(interviewRepository.findByInterviewerIdAndStatusAndScheduledAtBetween(
                eq(2L), eq(InterviewStatus.SCHEDULED), any(), any())).thenReturn(List.of());
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> {
            Interview saved = inv.getArgument(0);
            saved.setId(501L);
            return saved;
        });

        InterviewResponseDto result = interviewService.scheduleInterview(request);

        assertThat(result.getId()).isEqualTo(501L);
        assertThat(result.getStatus()).isEqualTo(InterviewStatus.SCHEDULED);
        assertThat(result.getScheduledAt()).isEqualTo(futureSlot);
        assertThat(result.getEndsAt()).isEqualTo(futureSlot.plusMinutes(60));
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.INTERVIEW_SCHEDULED);
        verify(applicationRepository).save(application);
        verify(notificationService).createNotification(
                eq(1L), contains("Your interview has been scheduled"), eq(NotificationType.INTERVIEW_SCHEDULED), eq(501L));
        verify(notificationService).createNotification(
                eq(2L), contains("assigned to interview"), eq(NotificationType.INTERVIEW_SCHEDULED), eq(501L));
    }

    @Test
    @DisplayName("Should reject scheduling an interview in the past")
    void scheduleInterview_rejectsPastDate() {
        InterviewRequestDto pastRequest = InterviewRequestDto.builder()
                .applicationId(30L)
                .interviewerId(2L)
                .scheduledAt(LocalDateTime.now().minusMinutes(30))
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/past")
                .build();

        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));

        assertThatThrownBy(() -> interviewService.scheduleInterview(pastRequest))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("future");

        verify(interviewRepository, never()).save(any());
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("Should detect overlapping interview times for the same interviewer")
    void scheduleInterview_detectsOverlappingInterviews() {
        Interview existing = Interview.builder()
                .id(400L)
                .application(application)
                .interviewer(recruiter)
                .scheduledAt(futureSlot.plusMinutes(30))
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/existing")
                .status(InterviewStatus.SCHEDULED)
                .build();

        InterviewRequestDto overlapping = InterviewRequestDto.builder()
                .applicationId(30L)
                .interviewerId(2L)
                .scheduledAt(futureSlot)
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/conflict")
                .build();

        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
        when(interviewRepository.findByInterviewerIdAndStatusAndScheduledAtBetween(
                eq(2L), eq(InterviewStatus.SCHEDULED), any(), any())).thenReturn(List.of(existing));

        assertThatThrownBy(() -> interviewService.scheduleInterview(overlapping))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("already booked");

        verify(interviewRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should cancel an active interview, revert application status, and notify candidate")
    void cancelInterview_cancelsScheduledInterview() {
        application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
        Interview scheduled = Interview.builder()
                .id(501L)
                .application(application)
                .interviewer(recruiter)
                .scheduledAt(futureSlot)
                .durationMinutes(60)
                .mode(InterviewMode.ONLINE)
                .meetingLink("https://meet.hiretrack.com/room-101")
                .status(InterviewStatus.SCHEDULED)
                .build();

        when(interviewRepository.findById(501L)).thenReturn(Optional.of(scheduled));
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> inv.getArgument(0));
        when(interviewRepository.existsByApplicationIdAndStatusAndIdNot(30L, InterviewStatus.SCHEDULED, 501L))
                .thenReturn(false);

        InterviewResponseDto result = interviewService.cancelInterview(501L);

        assertThat(result.getStatus()).isEqualTo(InterviewStatus.CANCELLED);
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.SHORTLISTED);
        verify(notificationService).createNotification(
                eq(1L), contains("Your interview has been cancelled"), eq(NotificationType.INTERVIEW_CANCELLED), eq(501L));
        verify(notificationService).createNotification(
                eq(2L), contains("has been cancelled"), eq(NotificationType.INTERVIEW_CANCELLED), eq(501L));
    }
}
