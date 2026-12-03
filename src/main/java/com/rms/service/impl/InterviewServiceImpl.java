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
import com.rms.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Interview scheduling with these validation rules:
 * 1. The interview date must be in the future.
 * 2. An interviewer cannot be double-booked: the proposed [start, end) range must not
 *    overlap any other SCHEDULED interview of the same interviewer.
 * 3. Required fields (application, interviewer, date, mode, link/location) cannot be empty.
 * 4. CANCELLED (and COMPLETED) interviews are not active: they never block a slot,
 *    cannot be edited or cancelled again, and are excluded from upcoming interviews.
 * 5. An interview must belong to a valid application that exists and is still open.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class InterviewServiceImpl implements InterviewService {

    private static final Logger log = LoggerFactory.getLogger(InterviewServiceImpl.class);

    /** Applications in these states can no longer be interviewed. */
    private static final Set<ApplicationStatus> CLOSED_APPLICATION_STATUSES =
            EnumSet.of(ApplicationStatus.HIRED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN);

    /** Only recruiters and admins may conduct interviews. */
    private static final Set<RoleType> INTERVIEWER_ROLES =
            EnumSet.of(RoleType.ROLE_RECRUITER, RoleType.ROLE_ADMIN);

    private static final Pattern URL_PATTERN = Pattern.compile("^https?://\\S+$");
    private static final DateTimeFormatter DISPLAY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final InterviewRepository interviewRepository;
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Override
    public InterviewResponseDto scheduleInterview(InterviewRequestDto request) {
        validateRequiredFields(request, true);

        Application application = findOpenApplication(request.getApplicationId());
        User interviewer = findInterviewer(request.getInterviewerId());
        int duration = resolveDuration(request.getDurationMinutes(), null);

        validateScheduleDetails(request, duration);
        ensureInterviewerIsFree(interviewer.getId(), request.getScheduledAt(), duration, null);

        Interview interview = Interview.builder()
                .application(application)
                .interviewer(interviewer)
                .scheduledAt(request.getScheduledAt())
                .durationMinutes(duration)
                .mode(request.getMode())
                .location(trimToNull(request.getLocation()))
                .meetingLink(trimToNull(request.getMeetingLink()))
                .status(InterviewStatus.SCHEDULED)
                .build();

        Interview saved = interviewRepository.save(interview);

        application.setStatus(ApplicationStatus.INTERVIEW_SCHEDULED);
        application.setReviewedBy(interviewer);
        String interviewerLabel = interviewer.getFirstName() != null
                ? interviewer.getFirstName() + (interviewer.getLastName() != null ? " " + interviewer.getLastName() : "")
                : interviewer.getUsername();
        application.setLastActionSummary("Scheduled interview with " + interviewerLabel);
        applicationRepository.save(application);

        notifyCandidate(
                application,
                String.format("Your interview has been scheduled for \"%s\" on %s.",
                        jobTitleOrDefault(application),
                        saved.getScheduledAt().format(DISPLAY_FORMAT)),
                NotificationType.INTERVIEW_SCHEDULED
        );

        return mapToDto(saved);
    }

    @Override
    public InterviewResponseDto updateInterview(Long interviewId, InterviewRequestDto request) {
        Interview interview = findInterview(interviewId);
        ensureActive(interview, "updated");
        validateRequiredFields(request, false);

        if (request.getApplicationId() != null
                && !request.getApplicationId().equals(interview.getApplication().getId())) {
            throw new InvalidRequestException("An interview cannot be moved to a different application");
        }
        // Rule 5: the application must still be open when the interview is changed.
        if (CLOSED_APPLICATION_STATUSES.contains(interview.getApplication().getStatus())) {
            throw new InvalidRequestException("Cannot update an interview for an application that is "
                    + interview.getApplication().getStatus());
        }

        User interviewer = findInterviewer(request.getInterviewerId());
        int duration = resolveDuration(request.getDurationMinutes(), interview.getDurationMinutes());

        validateScheduleDetails(request, duration);
        ensureInterviewerIsFree(interviewer.getId(), request.getScheduledAt(), duration, interview.getId());

        LocalDateTime previousScheduledAt = interview.getScheduledAt();
        Integer previousDuration = interview.getDurationMinutes();
        InterviewMode previousMode = interview.getMode();
        String previousLocation = interview.getLocation();
        String previousMeetingLink = interview.getMeetingLink();

        interview.setInterviewer(interviewer);
        interview.setScheduledAt(request.getScheduledAt());
        interview.setDurationMinutes(duration);
        interview.setMode(request.getMode());
        interview.setLocation(trimToNull(request.getLocation()));
        interview.setMeetingLink(trimToNull(request.getMeetingLink()));

        Interview saved = interviewRepository.save(interview);

        boolean scheduleChanged = !Objects.equals(previousScheduledAt, saved.getScheduledAt())
                || !Objects.equals(previousDuration, saved.getDurationMinutes())
                || previousMode != saved.getMode()
                || !Objects.equals(previousLocation, saved.getLocation())
                || !Objects.equals(previousMeetingLink, saved.getMeetingLink());

        if (scheduleChanged) {
            Application application = saved.getApplication();
            notifyCandidate(
                    application,
                    String.format("Your interview schedule has changed for \"%s\". New time: %s.",
                            jobTitleOrDefault(application),
                            saved.getScheduledAt().format(DISPLAY_FORMAT)),
                    NotificationType.INTERVIEW_RESCHEDULED
            );
        }

        return mapToDto(saved);
    }

    @Override
    public InterviewResponseDto cancelInterview(Long interviewId) {
        Interview interview = findInterview(interviewId);
        ensureActive(interview, "cancelled");

        interview.setStatus(InterviewStatus.CANCELLED);
        Interview saved = interviewRepository.save(interview);

        // Rule 4: once its last active interview is cancelled, the application is no longer
        // "interview scheduled" - move it back to SHORTLISTED.
        Application application = interview.getApplication();
        boolean hasOtherActive = interviewRepository.existsByApplicationIdAndStatusAndIdNot(
                application.getId(), InterviewStatus.SCHEDULED, interview.getId());
        if (!hasOtherActive && application.getStatus() == ApplicationStatus.INTERVIEW_SCHEDULED) {
            application.setStatus(ApplicationStatus.SHORTLISTED);
            application.setLastActionSummary("Cancelled interview (reverted to SHORTLISTED)");
            applicationRepository.save(application);
        }

        notifyCandidate(
                application,
                String.format("Your interview has been cancelled for \"%s\" (originally scheduled for %s).",
                        jobTitleOrDefault(application),
                        saved.getScheduledAt().format(DISPLAY_FORMAT)),
                NotificationType.INTERVIEW_CANCELLED
        );

        return mapToDto(saved);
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
        if (applicationId == null || !applicationRepository.existsById(applicationId)) {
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
        // Rule 4: only active (SCHEDULED) interviews count as upcoming.
        return interviewRepository
                .findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(InterviewStatus.SCHEDULED, LocalDateTime.now())
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    // ------------------------------------------------------------- validation

    /** Rule 3: required fields cannot be missing or blank. */
    private void validateRequiredFields(InterviewRequestDto request, boolean creating) {
        if (request == null) {
            throw new InvalidRequestException("Interview details are required");
        }
        if (creating && request.getApplicationId() == null) {
            throw new InvalidRequestException("Application ID is required to schedule an interview");
        }
        if (request.getInterviewerId() == null) {
            throw new InvalidRequestException("Interviewer ID is required");
        }
        if (request.getScheduledAt() == null) {
            throw new InvalidRequestException("Interview date and time is required");
        }
        if (request.getMode() == null) {
            throw new InvalidRequestException("Interview mode (ONLINE or ONSITE) is required");
        }
    }

    /** Rules 1 and 3: future date, valid duration, and mode-specific required fields. */
    private void validateScheduleDetails(InterviewRequestDto request, int duration) {
        if (!request.getScheduledAt().isAfter(LocalDateTime.now())) {
            throw new InvalidRequestException("Interview must be scheduled in the future");
        }
        if (duration < Interview.MIN_DURATION_MINUTES || duration > Interview.MAX_DURATION_MINUTES) {
            throw new InvalidRequestException("Interview duration must be between "
                    + Interview.MIN_DURATION_MINUTES + " and " + Interview.MAX_DURATION_MINUTES + " minutes");
        }

        String link = trimToNull(request.getMeetingLink());
        if (request.getMode() == InterviewMode.ONLINE) {
            if (link == null) {
                throw new InvalidRequestException("A meeting link is required for ONLINE interviews");
            }
            if (!URL_PATTERN.matcher(link).matches()) {
                throw new InvalidRequestException("Meeting link must start with http:// or https://");
            }
        }
        if (request.getMode() == InterviewMode.ONSITE && trimToNull(request.getLocation()) == null) {
            throw new InvalidRequestException("A location is required for ONSITE interviews");
        }
    }

    /**
     * Rule 2: the proposed [start, end) range must not overlap any other SCHEDULED
     * interview of the same interviewer. Two ranges overlap when
     * existingStart < proposedEnd AND proposedStart < existingEnd.
     * Back-to-back interviews (one ends exactly when the next starts) are allowed.
     */
    private void ensureInterviewerIsFree(Long interviewerId, LocalDateTime start, int duration, Long excludeInterviewId) {
        LocalDateTime end = start.plusMinutes(duration);

        // Any interview that could overlap must start after (start - longest possible interview)
        // and before the proposed end.
        LocalDateTime searchFrom = start.minusMinutes(Interview.MAX_DURATION_MINUTES);
        LocalDateTime searchTo = end.minusNanos(1);

        interviewRepository
                .findByInterviewerIdAndStatusAndScheduledAtBetween(interviewerId, InterviewStatus.SCHEDULED, searchFrom, searchTo)
                .stream()
                .filter(existing -> !existing.getId().equals(excludeInterviewId))
                .filter(existing -> existing.overlaps(start, end))
                .findFirst()
                .ifPresent(clash -> {
                    throw new InvalidRequestException("The interviewer is already booked from "
                            + clash.getScheduledAt().format(DISPLAY_FORMAT) + " to "
                            + clash.getEndsAt().format(DISPLAY_FORMAT)
                            + " (interview #" + clash.getId() + ")");
                });
    }

    /** Rule 4: only active (SCHEDULED) interviews can be changed. */
    private void ensureActive(Interview interview, String action) {
        if (!interview.isActive()) {
            throw new InvalidRequestException("Only scheduled interviews can be " + action
                    + ". Current status: " + interview.getStatus());
        }
    }

    /** Rule 5: the application must exist and must not be HIRED, REJECTED or WITHDRAWN. */
    private Application findOpenApplication(Long applicationId) {
        Application application = applicationRepository.findByIdWithDetails(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));

        if (CLOSED_APPLICATION_STATUSES.contains(application.getStatus())) {
            throw new InvalidRequestException("Cannot schedule an interview for an application that is " + application.getStatus());
        }
        return application;
    }

    private User findInterviewer(Long interviewerId) {
        User interviewer = userRepository.findById(interviewerId)
                .orElseThrow(() -> new ResourceNotFoundException("Interviewer not found with ID: " + interviewerId));

        boolean allowed = interviewer.getRoles().stream()
                .anyMatch(role -> INTERVIEWER_ROLES.contains(role.getName()));
        if (!allowed) {
            throw new InvalidRequestException("User " + interviewer.getUsername() + " is not a recruiter or admin and cannot conduct interviews");
        }
        if (!interviewer.isEnabled()) {
            throw new InvalidRequestException("Interviewer account " + interviewer.getUsername() + " is disabled");
        }
        return interviewer;
    }

    private Interview findInterview(Long interviewId) {
        return interviewRepository.findById(interviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview not found with ID: " + interviewId));
    }

    // ---------------------------------------------------------------- helpers

    /**
     * Persists a candidate notification using the candidate's User ID (never CandidateProfile ID).
     * Failures are logged and swallowed so notification errors never break interview workflows.
     */
    private void notifyCandidate(Application application, String message, NotificationType type) {
        if (notificationService == null
                || application == null
                || application.getCandidateProfile() == null
                || application.getCandidateProfile().getUser() == null
                || application.getCandidateProfile().getUser().getId() == null) {
            return;
        }
        Long recipientUserId = application.getCandidateProfile().getUser().getId();
        try {
            notificationService.createNotification(recipientUserId, message, type);
        } catch (RuntimeException ex) {
            log.warn("Failed to persist {} notification for application {} (user {}): {}",
                    type, application.getId(), recipientUserId, ex.getMessage());
        }
    }

    private static String jobTitleOrDefault(Application application) {
        if (application != null && application.getJob() != null && application.getJob().getTitle() != null) {
            return application.getJob().getTitle();
        }
        return "your job application";
    }

    private static int resolveDuration(Integer requested, Integer current) {
        if (requested != null) {
            return requested;
        }
        return current != null ? current : Interview.DEFAULT_DURATION_MINUTES;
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
                .durationMinutes(i.getDurationMinutes())
                .endsAt(i.getEndsAt())
                .mode(i.getMode())
                .location(i.getLocation())
                .meetingLink(i.getMeetingLink())
                .status(i.getStatus())
                .createdAt(i.getCreatedAt())
                .updatedAt(i.getUpdatedAt())
                .build();
    }
}
