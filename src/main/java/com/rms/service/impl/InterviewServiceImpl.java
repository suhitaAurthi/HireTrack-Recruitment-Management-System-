package com.rms.service.impl;

import com.rms.dto.*;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewRepository;
import com.rms.repository.JobRepository;
import com.rms.repository.UserRepository;
import com.rms.service.InterviewService;
import com.rms.service.NotificationService;
import com.rms.service.RecruiterTeamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Interview scheduling with authorization, team-scoped form metadata, validation,
 * and automatic notifications to BOTH the candidate and assigned interviewer.
 */
@Service
@Transactional
public class InterviewServiceImpl implements InterviewService {

    private static final Logger log = LoggerFactory.getLogger(InterviewServiceImpl.class);

    private static final Set<ApplicationStatus> CLOSED_APPLICATION_STATUSES =
            EnumSet.of(ApplicationStatus.HIRED, ApplicationStatus.REJECTED, ApplicationStatus.WITHDRAWN);

    private static final Set<RoleType> INTERVIEWER_ROLES =
            EnumSet.of(RoleType.ROLE_RECRUITER, RoleType.ROLE_ADMIN);

    private static final Pattern URL_PATTERN = Pattern.compile("^https?://\\S+$");
    private static final DateTimeFormatter DISPLAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final InterviewRepository interviewRepository;
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final JobRepository jobRepository;
    private final RecruiterTeamService recruiterTeamService;

    @Autowired
    public InterviewServiceImpl(InterviewRepository interviewRepository,
                                ApplicationRepository applicationRepository,
                                UserRepository userRepository,
                                NotificationService notificationService,
                                JobRepository jobRepository,
                                RecruiterTeamService recruiterTeamService) {
        this.interviewRepository = interviewRepository;
        this.applicationRepository = applicationRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.jobRepository = jobRepository;
        this.recruiterTeamService = recruiterTeamService;
    }

    /** Compatibility constructor for isolated unit tests. */
    public InterviewServiceImpl(InterviewRepository interviewRepository,
                                ApplicationRepository applicationRepository,
                                UserRepository userRepository,
                                NotificationService notificationService) {
        this(interviewRepository, applicationRepository, userRepository, notificationService, null, null);
    }

    @Override
    public InterviewResponseDto scheduleInterview(InterviewRequestDto request) {
        validateRequiredFields(request, true);

        Application application = findOpenApplication(request.getApplicationId());
        validateCandidateAndJobMatch(application, request);

        Job job = application.getJob();
        ensureVacancyEligibleForInterview(job);

        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        ensureActorAuthorizedForJob(currentUser, job);

        User interviewer = findInterviewer(request.getInterviewerId());
        ensureInterviewerAuthorizedForScope(currentUser, job, interviewer);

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
        applicationRepository.save(application);

        notifyInterviewParticipants(
                saved,
                NotificationType.INTERVIEW_SCHEDULED,
                String.format("Your interview has been scheduled for \"%s\" on %s.",
                        jobTitleOrDefault(application),
                        saved.getScheduledAt().format(DISPLAY_FORMAT)),
                String.format("You have been assigned to interview %s for \"%s\" on %s.",
                        candidateNameOrDefault(application),
                        jobTitleOrDefault(application),
                        saved.getScheduledAt().format(DISPLAY_FORMAT))
        );

        return mapToDto(saved);
    }

    @Override
    public InterviewResponseDto updateInterview(Long interviewId, InterviewRequestDto request) {
        Interview interview = findInterview(interviewId);
        ensureActive(interview, "updated");
        validateRequiredFields(request, false);

        Application application = interview.getApplication();
        if (request.getApplicationId() != null
                && !request.getApplicationId().equals(application.getId())) {
            throw new InvalidRequestException("An interview cannot be moved to a different application");
        }
        validateCandidateAndJobMatch(application, request);

        if (CLOSED_APPLICATION_STATUSES.contains(application.getStatus())) {
            throw new InvalidRequestException("Cannot update an interview for an application that is "
                    + application.getStatus());
        }

        Job job = application.getJob();
        ensureVacancyEligibleForInterview(job);

        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        ensureActorAuthorizedForJob(currentUser, job);

        User interviewer = findInterviewer(request.getInterviewerId());
        ensureInterviewerAuthorizedForScope(currentUser, job, interviewer);

        int duration = resolveDuration(request.getDurationMinutes(), interview.getDurationMinutes());
        validateScheduleDetails(request, duration);
        ensureInterviewerIsFree(interviewer.getId(), request.getScheduledAt(), duration, interview.getId());

        LocalDateTime previousScheduledAt = interview.getScheduledAt();
        Integer previousDuration = interview.getDurationMinutes();
        InterviewMode previousMode = interview.getMode();
        String previousLocation = interview.getLocation();
        String previousMeetingLink = interview.getMeetingLink();
        Long previousInterviewerId = interview.getInterviewer() != null ? interview.getInterviewer().getId() : null;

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
                || !Objects.equals(previousMeetingLink, saved.getMeetingLink())
                || !Objects.equals(previousInterviewerId, interviewer.getId());

        if (scheduleChanged) {
            notifyInterviewParticipants(
                    saved,
                    NotificationType.INTERVIEW_RESCHEDULED,
                    String.format("Your interview schedule has changed for \"%s\". New time: %s.",
                            jobTitleOrDefault(application),
                            saved.getScheduledAt().format(DISPLAY_FORMAT)),
                    String.format("Interview schedule updated for %s (\"%s\"). New time: %s.",
                            candidateNameOrDefault(application),
                            jobTitleOrDefault(application),
                            saved.getScheduledAt().format(DISPLAY_FORMAT))
            );
        }

        return mapToDto(saved);
    }

    @Override
    public InterviewResponseDto cancelInterview(Long interviewId) {
        Interview interview = findInterview(interviewId);
        ensureActive(interview, "cancelled");

        Application application = interview.getApplication();
        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        ensureActorAuthorizedForJob(currentUser, application.getJob());

        interview.setStatus(InterviewStatus.CANCELLED);
        Interview saved = interviewRepository.save(interview);

        boolean hasOtherActive = interviewRepository.existsByApplicationIdAndStatusAndIdNot(
                application.getId(), InterviewStatus.SCHEDULED, interview.getId());
        if (!hasOtherActive && application.getStatus() == ApplicationStatus.INTERVIEW_SCHEDULED) {
            application.setStatus(ApplicationStatus.SHORTLISTED);
            applicationRepository.save(application);
        }

        notifyInterviewParticipants(
                saved,
                NotificationType.INTERVIEW_CANCELLED,
                String.format("Your interview has been cancelled for \"%s\" (originally scheduled for %s).",
                        jobTitleOrDefault(application),
                        saved.getScheduledAt().format(DISPLAY_FORMAT)),
                String.format("The interview with %s for \"%s\" (scheduled for %s) has been cancelled.",
                        candidateNameOrDefault(application),
                        jobTitleOrDefault(application),
                        saved.getScheduledAt().format(DISPLAY_FORMAT))
        );

        return mapToDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public InterviewResponseDto getInterviewById(Long interviewId) {
        Interview interview = findInterview(interviewId);
        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        if (currentUser != null && !isAdminUser(currentUser)) {
            boolean isCandidateOwner = interview.getApplication() != null
                    && interview.getApplication().getCandidateProfile() != null
                    && interview.getApplication().getCandidateProfile().getUser() != null
                    && currentUser.getId().equals(interview.getApplication().getCandidateProfile().getUser().getId());
            boolean isAssignedInterviewer = interview.getInterviewer() != null
                    && currentUser.getId().equals(interview.getInterviewer().getId());
            boolean isAuthorizedRecruiter = hasRole(currentUser, RoleType.ROLE_RECRUITER)
                    && canRecruiterAccessJob(currentUser, interview.getApplication() != null ? interview.getApplication().getJob() : null);

            if (!isCandidateOwner && !isAssignedInterviewer && !isAuthorizedRecruiter) {
                throw new AccessDeniedException("You do not have permission to view this interview");
            }
        }
        return mapToDto(interview);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewResponseDto> getAllInterviews() {
        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        return interviewRepository.findAll(Sort.by(Sort.Direction.ASC, "scheduledAt"))
                .stream()
                .filter(i -> isVisibleToStaff(currentUser, i))
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewResponseDto> getInterviewsByApplication(Long applicationId) {
        if (applicationId == null) {
            throw new ResourceNotFoundException("Application not found with ID: null");
        }
        if (userRepository != null && getCurrentAuthenticatedUserIfAvailable() != null) {
            Application app = applicationRepository.findByIdWithDetails(applicationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));
            User currentUser = getCurrentAuthenticatedUserIfAvailable();
            if (!isAdminUser(currentUser)) {
                boolean isCandidate = app.getCandidateProfile() != null
                        && app.getCandidateProfile().getUser() != null
                        && currentUser.getId().equals(app.getCandidateProfile().getUser().getId());
                if (!isCandidate) {
                    ensureActorAuthorizedForJob(currentUser, app.getJob());
                }
            }
        } else if (!applicationRepository.existsById(applicationId)) {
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
        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        return interviewRepository
                .findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(InterviewStatus.SCHEDULED, LocalDateTime.now())
                .stream()
                .filter(i -> isVisibleToStaff(currentUser, i))
                .map(this::mapToDto)
                .toList();
    }

    @Override
    public InterviewFormDto getInterviewFormMetadata(Long applicationId, Long jobId) {
        if (jobRepository != null) {
            jobRepository.expirePastDeadlineJobs(LocalDate.now());
        }

        User currentUser = getCurrentAuthenticatedUserIfAvailable();
        boolean admin = currentUser != null && isAdminUser(currentUser);

        // 1. Load eligible PUBLISHED vacancies for the current recruiter/team (or all PUBLISHED for admin)
        List<Job> accessibleJobs = loadEligibleVacanciesForForm(currentUser, admin);
        Set<Long> eligibleJobIds = accessibleJobs.stream().map(Job::getId).collect(Collectors.toSet());

        List<InterviewVacancyOptionDto> vacancyOptions = accessibleJobs.stream()
                .map(j -> InterviewVacancyOptionDto.builder()
                        .jobId(j.getId())
                        .title(j.getTitle())
                        .department(j.getDepartment())
                        .location(j.getLocation())
                        .status(j.getEffectiveStatus())
                        .teamName(j.getTeam() != null ? j.getTeam().getName() : null)
                        .deadlineFormatted(j.getApplicationDeadline() != null ? j.getApplicationDeadline().format(DATE_FORMAT) : null)
                        .build())
                .toList();

        // 2. Load eligible open applications for those vacancies (filtered by jobId if provided)
        Long selectedJobId = jobId;
        String candidateFullName = null;
        String jobTitle = null;

        if (applicationId != null) {
            Application app = applicationRepository.findByIdWithDetails(applicationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));
            ensureActorAuthorizedForJob(currentUser, app.getJob());
            jobTitle = app.getJob() != null ? app.getJob().getTitle() : null;
            selectedJobId = app.getJob() != null ? app.getJob().getId() : selectedJobId;
            candidateFullName = candidateNameOrDefault(app);
        }

        final Long filterJobId = selectedJobId;
        List<InterviewCandidateOptionDto> candidateOptions = applicationRepository.findAllWithDetails()
                .stream()
                .filter(a -> a.getJob() != null && eligibleJobIds.contains(a.getJob().getId()))
                .filter(a -> !CLOSED_APPLICATION_STATUSES.contains(a.getStatus()))
                .filter(a -> filterJobId == null || filterJobId.equals(a.getJob().getId()))
                .map(a -> {
                    CandidateProfile cp = a.getCandidateProfile();
                    User u = cp != null ? cp.getUser() : null;
                    return InterviewCandidateOptionDto.builder()
                            .applicationId(a.getId())
                            .candidateId(cp != null ? cp.getId() : null)
                            .candidateFullName(fullName(u))
                            .candidateEmail(u != null ? u.getEmail() : null)
                            .jobId(a.getJob().getId())
                            .jobTitle(a.getJob().getTitle())
                            .applicationStatus(a.getStatus())
                            .build();
                })
                .toList();

        // 3. Load eligible interviewers (current recruiter + approved teammates; or all recruiters/admins for admin)
        List<UserResponseDto> interviewerOptions = loadEligibleInterviewers(currentUser, admin, selectedJobId);

        return InterviewFormDto.builder()
                .applicationId(applicationId)
                .jobId(selectedJobId)
                .candidateFullName(candidateFullName)
                .jobTitle(jobTitle)
                .currentRecruiterId(currentUser != null ? currentUser.getId() : null)
                .currentRecruiterName(currentUser != null ? fullName(currentUser) : null)
                .eligibleVacancies(vacancyOptions)
                .eligibleCandidates(candidateOptions)
                .availableModes(Arrays.asList(InterviewMode.ONLINE, InterviewMode.ONSITE))
                .eligibleInterviewers(interviewerOptions)
                .defaultDurationMinutes(Interview.DEFAULT_DURATION_MINUTES)
                .recommendedDateTime(LocalDateTime.now().plusDays(1).withMinute(0).withSecond(0).withNano(0))
                .build();
    }

    // --------------------------------------------------- authorization & scope

    private List<Job> loadEligibleVacanciesForForm(User currentUser, boolean admin) {
        if (jobRepository == null) {
            return List.of();
        }
        List<Job> jobs;
        if (admin || currentUser == null) {
            jobs = jobRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
        } else {
            Set<Long> approvedTeamIds = recruiterTeamService != null
                    ? recruiterTeamService.getApprovedTeamIds(currentUser.getId())
                    : Collections.emptySet();
            jobs = approvedTeamIds.isEmpty()
                    ? jobRepository.findByCreatedByIdOrderByCreatedAtDesc(currentUser.getId())
                    : jobRepository.findVisibleToRecruiter(currentUser.getId(), approvedTeamIds);
        }
        return jobs.stream()
                .filter(Job::isEligibleForInterviews)
                .toList();
    }

    private List<UserResponseDto> loadEligibleInterviewers(User currentUser, boolean admin, Long selectedJobId) {
        List<User> allEnabledStaff = userRepository.findAll().stream()
                .filter(User::isEnabled)
                .filter(u -> u.getRoles().stream().anyMatch(r -> INTERVIEWER_ROLES.contains(r.getName())))
                .toList();

        if (admin || currentUser == null) {
            return allEnabledStaff.stream().map(this::mapUserToDto).toList();
        }

        Set<Long> allowedIds = new HashSet<>();
        allowedIds.add(currentUser.getId());

        if (selectedJobId != null && jobRepository != null) {
            Job selectedJob = jobRepository.findById(selectedJobId).orElse(null);
            if (selectedJob != null && selectedJob.getTeam() != null && selectedJob.getTeam().isApproved()
                    && recruiterTeamService != null) {
                allowedIds.addAll(recruiterTeamService.getApprovedTeammateIds(currentUser.getId()));
            }
        } else if (recruiterTeamService != null) {
            allowedIds.addAll(recruiterTeamService.getApprovedTeammateIds(currentUser.getId()));
        }

        return allEnabledStaff.stream()
                .filter(u -> allowedIds.contains(u.getId()))
                .map(this::mapUserToDto)
                .toList();
    }

    private void ensureVacancyEligibleForInterview(Job job) {
        if (job == null) {
            throw new InvalidRequestException("Application does not reference a valid job vacancy");
        }
        job.syncExpirationIfNeeded();
        JobStatus effective = job.getEffectiveStatus();
        if (effective != JobStatus.PUBLISHED) {
            throw new InvalidRequestException(
                    "Cannot schedule or update an interview for a vacancy with status " + effective
                            + ". Only PUBLISHED active vacancies are eligible.");
        }
    }

    private void validateCandidateAndJobMatch(Application application, InterviewRequestDto request) {
        if (request.getJobId() != null && (application.getJob() == null
                || !request.getJobId().equals(application.getJob().getId()))) {
            throw new InvalidRequestException("The selected application does not belong to the selected vacancy");
        }
        if (request.getCandidateId() != null && (application.getCandidateProfile() == null
                || !request.getCandidateId().equals(application.getCandidateProfile().getId()))) {
            throw new InvalidRequestException("The selected application does not belong to the selected candidate");
        }
    }

    private void ensureActorAuthorizedForJob(User currentUser, Job job) {
        if (currentUser == null || isAdminUser(currentUser)) {
            return;
        }
        if (!canRecruiterAccessJob(currentUser, job)) {
            throw new AccessDeniedException("You are not authorized to schedule or manage interviews for another recruiter's vacancy");
        }
    }

    private boolean canRecruiterAccessJob(User recruiter, Job job) {
        if (recruiter == null || job == null) {
            return false;
        }
        if (isAdminUser(recruiter)) {
            return true;
        }
        if (job.getCreatedBy() != null && job.getCreatedBy().getId().equals(recruiter.getId())) {
            return true;
        }
        if (job.getTeam() != null
                && job.getTeam().isApproved()
                && recruiterTeamService != null
                && recruiterTeamService.isApprovedMember(job.getTeam().getId(), recruiter.getId())) {
            return true;
        }
        return false;
    }

    private void ensureInterviewerAuthorizedForScope(User currentUser, Job job, User interviewer) {
        if (currentUser == null || isAdminUser(currentUser)) {
            return;
        }
        if (interviewer.getId().equals(currentUser.getId())) {
            return;
        }
        if (job != null
                && job.getTeam() != null
                && job.getTeam().isApproved()
                && recruiterTeamService != null
                && recruiterTeamService.isApprovedMember(job.getTeam().getId(), currentUser.getId())
                && recruiterTeamService.isApprovedMember(job.getTeam().getId(), interviewer.getId())) {
            return;
        }
        if (recruiterTeamService != null
                && recruiterTeamService.getApprovedTeammateIds(currentUser.getId()).contains(interviewer.getId())) {
            return;
        }
        throw new AccessDeniedException("The selected interviewer must be you or a member of your approved recruiter team");
    }

    private boolean isVisibleToStaff(User currentUser, Interview interview) {
        if (currentUser == null || isAdminUser(currentUser)) {
            return true;
        }
        if (interview.getInterviewer() != null && currentUser.getId().equals(interview.getInterviewer().getId())) {
            return true;
        }
        return interview.getApplication() != null && canRecruiterAccessJob(currentUser, interview.getApplication().getJob());
    }

    // ------------------------------------------------------------- validation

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

    private void ensureInterviewerIsFree(Long interviewerId, LocalDateTime start, int duration, Long excludeInterviewId) {
        LocalDateTime end = start.plusMinutes(duration);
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

    private void ensureActive(Interview interview, String action) {
        if (!interview.isActive()) {
            throw new InvalidRequestException("Only scheduled interviews can be " + action
                    + ". Current status: " + interview.getStatus());
        }
    }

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

    // ---------------------------------------------------------- notifications

    private void notifyInterviewParticipants(Interview interview, NotificationType type,
                                             String candidateMessage, String interviewerMessage) {
        if (notificationService == null || interview == null) {
            return;
        }
        Long interviewId = interview.getId();
        Long candidateUserId = resolveCandidateUserId(interview.getApplication());
        Long interviewerUserId = interview.getInterviewer() != null ? interview.getInterviewer().getId() : null;

        if (candidateUserId != null) {
            sendSafely(candidateUserId, candidateMessage, type, interviewId);
        }
        if (interviewerUserId != null && !interviewerUserId.equals(candidateUserId)) {
            sendSafely(interviewerUserId, interviewerMessage, type, interviewId);
        }
    }

    private void sendSafely(Long recipientUserId, String message, NotificationType type, Long interviewId) {
        try {
            notificationService.createNotification(recipientUserId, message, type, interviewId);
        } catch (RuntimeException ex) {
            log.warn("Failed to persist {} notification for interview {} (user {}): {}",
                    type, interviewId, recipientUserId, ex.getMessage());
        }
    }

    private static Long resolveCandidateUserId(Application application) {
        if (application == null
                || application.getCandidateProfile() == null
                || application.getCandidateProfile().getUser() == null) {
            return null;
        }
        return application.getCandidateProfile().getUser().getId();
    }

    // ---------------------------------------------------------------- helpers

    private User getCurrentAuthenticatedUserIfAvailable() {
        if (userRepository == null) {
            return null;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        return userRepository.findByUsername(auth.getName()).orElse(null);
    }

    private static boolean isAdminUser(User user) {
        return hasRole(user, RoleType.ROLE_ADMIN);
    }

    private static boolean hasRole(User user, RoleType roleType) {
        return user.getRoles() != null && user.getRoles().stream()
                .anyMatch(r -> r.getName() == roleType);
    }

    private static String jobTitleOrDefault(Application application) {
        if (application != null && application.getJob() != null && application.getJob().getTitle() != null) {
            return application.getJob().getTitle();
        }
        return "your job application";
    }

    private static String candidateNameOrDefault(Application application) {
        if (application != null && application.getCandidateProfile() != null) {
            return fullName(application.getCandidateProfile().getUser());
        }
        return "Candidate";
    }

    private static int resolveDuration(Integer requested, Integer current) {
        if (requested != null) {
            return requested;
        }
        return current != null ? current : Interview.DEFAULT_DURATION_MINUTES;
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String fullName(User user) {
        if (user == null) return "Unknown";
        if (user.getFirstName() != null) {
            return user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "");
        }
        return user.getUsername();
    }

    private UserResponseDto mapUserToDto(User u) {
        Set<String> roleNames = u.getRoles().stream()
                .map(role -> role.getName().name())
                .collect(Collectors.toSet());

        return UserResponseDto.builder()
                .id(u.getId())
                .username(u.getUsername())
                .email(u.getEmail())
                .firstName(u.getFirstName())
                .lastName(u.getLastName())
                .enabled(u.isEnabled())
                .roles(roleNames)
                .createdAt(u.getCreatedAt())
                .build();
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
