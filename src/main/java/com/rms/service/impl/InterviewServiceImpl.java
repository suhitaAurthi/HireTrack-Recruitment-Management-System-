package com.rms.service.impl;

import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewRepository;
import com.rms.repository.UserRepository;
import com.rms.service.InterviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional
public class InterviewServiceImpl implements InterviewService {

    /** Assumed length of one interview slot, used for the double-booking check. */
    static final long SLOT_MINUTES = 60;

    /** Applications in these states can no longer be interviewed. */
    private static final Set<ApplicationStatus> CLOSED_APPLICATION_STATUSES =
            EnumSet.of(ApplicationStatus.HIRED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN);

    /** Only recruiters and admins may conduct interviews. */
    private static final Set<RoleType> INTERVIEWER_ROLES =
            EnumSet.of(RoleType.ROLE_RECRUITER, RoleType.ROLE_ADMIN);

    private final InterviewRepository interviewRepository;
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;

    @Override
    public InterviewResponseDto scheduleInterview(InterviewRequestDto request) {
        if (request.getApplicationId() == null) {
            throw new InvalidRequestException("Application ID is required to schedule an interview");
        }

        Application application = applicationRepository.findByIdWithDetails(request.getApplicationId())
                .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + request.getApplicationId()));

        if (CLOSED_APPLICATION_STATUSES.contains(application.getStatus())) {
            throw new InvalidRequestException("Cannot schedule an interview for an application that is " + application.getStatus());
        }

        User interviewer = findInterviewer(request.getInterviewerId());
        validateScheduleDetails(request);
        ensureInterviewerIsFree(interviewer.getId(), request.getScheduledAt(), null);

        Interview interview = Interview.builder()
                .application(application)
                .interviewer(interviewer)
                .scheduledAt(request.getScheduledAt())
                .mode(request.getMode())
                .location(trimToNull(request.getLocation()))
                .meetingLink(trimToNull(request.getMeetingLink()))
                .status(InterviewStatus.SCHEDULED)
                .build();

        Interview saved = interviewRepository.save(interview);

        application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
        applicationRepository.save(application);

        return mapToDto(saved);
    }

    @Override
    public InterviewResponseDto updateInterview(Long interviewId, InterviewRequestDto request) {
        Interview interview = findInterview(interviewId);

        if (interview.getStatus() != InterviewStatus.SCHEDULED) {
            throw new InvalidRequestException("Only scheduled interviews can be updated. Current status: " + interview.getStatus());
        }
        if (request.getApplicationId() != null
                && !request.getApplicationId().equals(interview.getApplication().getId())) {
            throw new InvalidRequestException("An interview cannot be moved to a different application");
        }

        User interviewer = findInterviewer(request.getInterviewerId());
        validateScheduleDetails(request);
        ensureInterviewerIsFree(interviewer.getId(), request.getScheduledAt(), interview.getId());

        interview.setInterviewer(interviewer);
        interview.setScheduledAt(request.getScheduledAt());
        interview.setMode(request.getMode());
        interview.setLocation(trimToNull(request.getLocation()));
        interview.setMeetingLink(trimToNull(request.getMeetingLink()));

        return mapToDto(interviewRepository.save(interview));
    }

    @Override
    public InterviewResponseDto cancelInterview(Long interviewId) {
        Interview interview = findInterview(interviewId);

        if (interview.getStatus() != InterviewStatus.SCHEDULED) {
            throw new InvalidRequestException("Only scheduled interviews can be cancelled. Current status: " + interview.getStatus());
        }

        interview.setStatus(InterviewStatus.CANCELLED);
        return mapToDto(interviewRepository.save(interview));
    }

    @Override
    @Transactional(readOnly = true)
    public InterviewResponseDto getInterviewById(Long interviewId) {
        return mapToDto(findInterview(interviewId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewResponseDto> getAllInterviews() {
        return interviewRepository.findAll(Sort.by(Sort.Direction.ASC, "scheduledAt"))
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewResponseDto> getInterviewsByApplication(Long applicationId) {
        if (!applicationRepository.existsById(applicationId)) {
            throw new ResourceNotFoundException("Application not found with ID: " + applicationId);
        }
        return interviewRepository.findByApplicationIdOrderByScheduledAtAsc(applicationId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewResponseDto> getUpcomingInterviews() {
        return interviewRepository
                .findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(InterviewStatus.SCHEDULED, LocalDateTime.now())
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    // ---------------------------------------------------------------- helpers

    private Interview findInterview(Long interviewId) {
        return interviewRepository.findById(interviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview not found with ID: " + interviewId));
    }

    private User findInterviewer(Long interviewerId) {
        User interviewer = userRepository.findById(interviewerId)
                .orElseThrow(() -> new ResourceNotFoundException("Interviewer not found with ID: " + interviewerId));

        boolean allowed = interviewer.getRoles().stream()
                .anyMatch(role -> INTERVIEWER_ROLES.contains(role.getName()));
        if (!allowed) {
            throw new InvalidRequestException("User " + interviewer.getUsername() + " is not a recruiter or admin and cannot conduct interviews");
        }
        return interviewer;
    }

    private void validateScheduleDetails(InterviewRequestDto request) {
        if (request.getScheduledAt() == null || !request.getScheduledAt().isAfter(LocalDateTime.now())) {
            throw new InvalidRequestException("Interview must be scheduled in the future");
        }
        if (request.getMode() == InterviewMode.ONLINE && trimToNull(request.getMeetingLink()) == null) {
            throw new InvalidRequestException("A meeting link is required for ONLINE interviews");
        }
        if (request.getMode() == InterviewMode.ONSITE && trimToNull(request.getLocation()) == null) {
            throw new InvalidRequestException("A location is required for ONSITE interviews");
        }
    }

    /**
     * Rejects the request if the interviewer already has another SCHEDULED interview
     * that overlaps the requested slot. excludeInterviewId lets an update ignore itself.
     */
    private void ensureInterviewerIsFree(Long interviewerId, LocalDateTime start, Long excludeInterviewId) {
        LocalDateTime windowStart = start.minusMinutes(SLOT_MINUTES - 1);
        LocalDateTime windowEnd = start.plusMinutes(SLOT_MINUTES - 1);

        boolean clash = interviewRepository.findByInterviewerIdAndScheduledAtBetween(interviewerId, windowStart, windowEnd)
                .stream()
                .filter(i -> i.getStatus() == InterviewStatus.SCHEDULED)
                .anyMatch(i -> !i.getId().equals(excludeInterviewId));

        if (clash) {
            throw new InvalidRequestException("The interviewer already has an interview scheduled around " + start);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String fullName(User user) {
        if (user == null) {
            return "Unknown";
        }
        if (user.getFirstName() != null) {
            return user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "");
        }
        return user.getUsername();
    }

    private InterviewResponseDto mapToDto(Interview i) {
        Application application = i.getApplication();
        Job job = application != null ? application.getJob() : null;
        CandidateProfile profile = application != null ? application.getCandidateProfile() : null;
        User candidate = profile != null ? profile.getUser() : null;
        User interviewer = i.getInterviewer();

        return InterviewResponseDto.builder()
                .id(i.getId())
                .applicationId(application != null ? application.getId() : null)
                .jobId(job != null ? job.getId() : null)
                .jobTitle(job != null ? job.getTitle() : null)
                .candidateId(profile != null ? profile.getId() : null)
                .candidateFullName(fullName(candidate))
                .candidateEmail(candidate != null ? candidate.getEmail() : null)
                .interviewerId(interviewer != null ? interviewer.getId() : null)
                .interviewerFullName(fullName(interviewer))
                .scheduledAt(i.getScheduledAt())
                .mode(i.getMode())
                .location(i.getLocation())
                .meetingLink(i.getMeetingLink())
                .status(i.getStatus())
                .createdAt(i.getCreatedAt())
                .updatedAt(i.getUpdatedAt())
                .build();
    }
}
