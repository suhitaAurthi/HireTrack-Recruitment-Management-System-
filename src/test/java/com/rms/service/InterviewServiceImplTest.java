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

    @InjectMocks private InterviewServiceImpl interviewService;

    private Application application;
    private User recruiter;
    private LocalDateTime tomorrow;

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

        tomorrow = LocalDateTime.now().plusDays(1).withNano(0);
    }

    private InterviewRequestDto onlineRequest() {
        return InterviewRequestDto.builder()
                .applicationId(30L).interviewerId(2L).scheduledAt(tomorrow)
                .mode(InterviewMode.ONLINE).meetingLink("https://meet.example.com/abc").build();
    }

    @Test
    void scheduleInterview_savesInterviewAndMarksApplicationInterviewScheduled() {
        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
        when(interviewRepository.findByInterviewerIdAndScheduledAtBetween(eq(2L), any(), any())).thenReturn(List.of());
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> {
            Interview i = inv.getArgument(0);
            i.setId(100L);
            return i;
        });

        InterviewResponseDto result = interviewService.scheduleInterview(onlineRequest());

        assertThat(result.getId()).isEqualTo(100L);
        assertThat(result.getStatus()).isEqualTo(InterviewStatus.SCHEDULED);
        assertThat(result.getCandidateFullName()).isEqualTo("Ana");
        assertThat(result.getInterviewerFullName()).isEqualTo("Rita Khan");
        assertThat(result.getJobTitle()).isEqualTo("Java Developer");
        assertThat(application.getStatus()).isEqualTo(ApplicationStatus.INTERVIEW_SCHEDULED);
        verify(applicationRepository).save(application);
    }

    @Test
    void scheduleInterview_rejectsWithdrawnApplication() {
        application.setStatus(ApplicationStatus.WITHDRAWN);
        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));

        assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                .isInstanceOf(InvalidRequestException.class);
        verify(interviewRepository, never()).save(any());
    }

    @Test
    void scheduleInterview_rejectsCandidateAsInterviewer() {
        User candidateOnly = User.builder().id(2L).username("cand2")
                .roles(Set.of(Role.builder().name(RoleType.ROLE_CANDIDATE).build())).build();
        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(candidateOnly));

        assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("cannot conduct interviews");
    }

    @Test
    void scheduleInterview_requiresMeetingLinkForOnline() {
        InterviewRequestDto request = onlineRequest();
        request.setMeetingLink("  ");
        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));

        assertThatThrownBy(() -> interviewService.scheduleInterview(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("meeting link");
    }

    @Test
    void scheduleInterview_rejectsDoubleBookedInterviewer() {
        Interview existing = Interview.builder().id(99L).interviewer(recruiter)
                .scheduledAt(tomorrow.plusMinutes(30)).status(InterviewStatus.SCHEDULED).build();
        when(applicationRepository.findByIdWithDetails(30L)).thenReturn(Optional.of(application));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
        when(interviewRepository.findByInterviewerIdAndScheduledAtBetween(eq(2L), any(), any()))
                .thenReturn(List.of(existing));

        assertThatThrownBy(() -> interviewService.scheduleInterview(onlineRequest()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("already has an interview");
    }

    @Test
    void updateInterview_ignoresItselfInDoubleBookingCheck() {
        Interview existing = Interview.builder().id(100L).application(application).interviewer(recruiter)
                .scheduledAt(tomorrow).mode(InterviewMode.ONLINE).meetingLink("old")
                .status(InterviewStatus.SCHEDULED).build();
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
        when(userRepository.findById(2L)).thenReturn(Optional.of(recruiter));
        when(interviewRepository.findByInterviewerIdAndScheduledAtBetween(eq(2L), any(), any()))
                .thenReturn(List.of(existing));
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> inv.getArgument(0));

        InterviewRequestDto request = onlineRequest();
        request.setScheduledAt(tomorrow.plusMinutes(15));
        InterviewResponseDto result = interviewService.updateInterview(100L, request);

        assertThat(result.getScheduledAt()).isEqualTo(tomorrow.plusMinutes(15));
        assertThat(result.getMeetingLink()).isEqualTo("https://meet.example.com/abc");
    }

    @Test
    void cancelInterview_setsStatusCancelled_andCannotCancelTwice() {
        Interview existing = Interview.builder().id(100L).application(application).interviewer(recruiter)
                .scheduledAt(tomorrow).status(InterviewStatus.SCHEDULED).build();
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(existing));
        when(interviewRepository.save(any(Interview.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(interviewService.cancelInterview(100L).getStatus()).isEqualTo(InterviewStatus.CANCELLED);
        assertThatThrownBy(() -> interviewService.cancelInterview(100L))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void getInterviewById_throwsWhenMissing() {
        when(interviewRepository.findById(anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> interviewService.getInterviewById(5L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getInterviewsByApplication_throwsWhenApplicationMissing() {
        when(applicationRepository.existsById(30L)).thenReturn(false);

        assertThatThrownBy(() -> interviewService.getInterviewsByApplication(30L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getUpcomingInterviews_queriesScheduledFutureInterviews() {
        Interview upcoming = Interview.builder().id(1L).application(application).interviewer(recruiter)
                .scheduledAt(tomorrow).status(InterviewStatus.SCHEDULED).build();
        when(interviewRepository.findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(eq(InterviewStatus.SCHEDULED), any()))
                .thenReturn(List.of(upcoming));

        assertThat(interviewService.getUpcomingInterviews()).hasSize(1);
    }
}
