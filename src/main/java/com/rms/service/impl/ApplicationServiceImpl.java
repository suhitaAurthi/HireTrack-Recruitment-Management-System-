package com.rms.service.impl;

import com.rms.dto.ApplicationApplyRequestDto;
import com.rms.dto.ApplicationResponseDto;
import com.rms.dto.ApplicationStatusUpdateRequestDto;
import com.rms.entity.*;
import com.rms.exception.DuplicateResourceException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.pattern.bridge.CandidateStatusNotification;
import com.rms.pattern.factory.ApplicationFactory;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.CandidateProfileRepository;
import com.rms.repository.JobRepository;
import com.rms.repository.UserRepository;
import com.rms.service.ApplicationService;
import com.rms.service.NotificationService;
import com.rms.service.RecruiterTeamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Service
@Transactional
public class ApplicationServiceImpl implements ApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ApplicationServiceImpl.class);

    /** Final hiring decision statuses that trigger a candidate decision notification. */
    private static final Set<ApplicationStatus> FINAL_DECISION_STATUSES =
            EnumSet.of(ApplicationStatus.HIRED, ApplicationStatus.REJECTED);

    private final ApplicationRepository applicationRepository;
    private final JobRepository jobRepository;
    private final CandidateProfileRepository candidateProfileRepository;
    private final UserRepository userRepository;
    private final ApplicationFactory applicationFactory;
    private final CandidateStatusNotification candidateStatusNotification;
    private final NotificationService notificationService;
    private final RecruiterTeamService recruiterTeamService;

    @Autowired
    public ApplicationServiceImpl(ApplicationRepository applicationRepository,
                                  JobRepository jobRepository,
                                  CandidateProfileRepository candidateProfileRepository,
                                  UserRepository userRepository,
                                  ApplicationFactory applicationFactory,
                                  CandidateStatusNotification candidateStatusNotification,
                                  NotificationService notificationService,
                                  RecruiterTeamService recruiterTeamService) {
        this.applicationRepository = applicationRepository;
        this.jobRepository = jobRepository;
        this.candidateProfileRepository = candidateProfileRepository;
        this.userRepository = userRepository;
        this.applicationFactory = applicationFactory;
        this.candidateStatusNotification = candidateStatusNotification;
        this.notificationService = notificationService;
        this.recruiterTeamService = recruiterTeamService;
    }

    /** Backwards-compatible constructor for isolated unit tests. */
    public ApplicationServiceImpl(ApplicationRepository applicationRepository,
                                  JobRepository jobRepository,
                                  CandidateProfileRepository candidateProfileRepository,
                                  UserRepository userRepository,
                                  ApplicationFactory applicationFactory,
                                  CandidateStatusNotification candidateStatusNotification,
                                  NotificationService notificationService) {
        this(applicationRepository, jobRepository, candidateProfileRepository, userRepository,
                applicationFactory, candidateStatusNotification, notificationService, null);
    }

    @Override
    public ApplicationResponseDto applyForJob(ApplicationApplyRequestDto request) {
        String username = getAuthenticatedUsername();

        CandidateProfile candidateProfile = candidateProfileRepository.findByUserUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate profile must be created before applying for jobs"));

        Job job = jobRepository.findById(request.getJobId())
                .filter(Job::isVisibleToCandidates)
                .orElseThrow(() -> new ResourceNotFoundException("Job vacancy not found or no longer active with ID: " + request.getJobId()));

        if (applicationRepository.existsByCandidateProfileIdAndJobId(candidateProfile.getId(), job.getId())) {
            throw new DuplicateResourceException("You have already submitted an application for the position: " + job.getTitle());
        }

        Application application = applicationFactory.createInitialApplication(candidateProfile, job, request.getCoverLetter());
        application.setLastActionSummary("Submitted by candidate (@" + username + ")");
        Application saved = applicationRepository.save(application);

        User user = candidateProfile.getUser();
        String candidateName = (user.getFirstName() != null) ? user.getFirstName() : user.getUsername();
        candidateStatusNotification.notifyStatusChange(user.getEmail(), candidateName, job.getTitle(), ApplicationStatus.SUBMITTED);

        return mapToDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApplicationResponseDto> getMyApplications() {
        String username = getAuthenticatedUsername();

        CandidateProfile candidateProfile = candidateProfileRepository.findByUserUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate profile not found for user: " + username));

        return applicationRepository.findByCandidateProfileIdWithJob(candidateProfile.getId())
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApplicationResponseDto> getAllApplications() {
        User currentStaff = getCurrentStaffRecruiterIfScoped();
        return applicationRepository.findAllWithDetails()
                .stream()
                .filter(a -> currentStaff == null || canRecruiterAccessJob(currentStaff, a.getJob()))
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApplicationResponseDto> getApplicationsByJob(Long jobId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job vacancy not found with ID: " + jobId));

        User currentStaff = getCurrentStaffRecruiterIfScoped();
        if (currentStaff != null && !canRecruiterAccessJob(currentStaff, job)) {
            throw new AccessDeniedException("You do not have permission to view applications for another recruiter's vacancy");
        }

        return applicationRepository.findByJobIdWithCandidate(jobId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ApplicationResponseDto getApplicationById(Long applicationId) {
        Application application = applicationRepository.findByIdWithDetails(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));

        User currentStaff = getCurrentStaffRecruiterIfScoped();
        if (currentStaff != null && !canRecruiterAccessJob(currentStaff, application.getJob())) {
            throw new AccessDeniedException("You do not have permission to view another recruiter's application");
        }

        return mapToDto(application);
    }

    @Override
    public ApplicationResponseDto updateApplicationStatus(Long applicationId, ApplicationStatusUpdateRequestDto request) {
        Application application = applicationRepository.findByIdWithDetails(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));

        User currentStaff = getCurrentStaffRecruiterIfScoped();
        if (currentStaff != null && !canRecruiterAccessJob(currentStaff, application.getJob())) {
            throw new AccessDeniedException("You do not have permission to update applications for another recruiter's vacancy");
        }

        if (application.getStatus() == ApplicationStatus.WITHDRAWN) {
            throw new IllegalStateException("Cannot change status of an application that was withdrawn by the candidate");
        }

        ApplicationStatus previousStatus = application.getStatus();
        application.setStatus(request.getStatus());
        if (request.getRecruiterNotes() != null) {
            application.setRecruiterNotes(request.getRecruiterNotes().trim());
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actorUsername = (auth != null && auth.isAuthenticated()) ? auth.getName() : null;
        User reviewer = (actorUsername != null) ? userRepository.findByUsername(actorUsername).orElse(null) : null;
        if (reviewer != null) {
            application.setReviewedBy(reviewer);
            String reviewerName = reviewer.getFirstName() != null
                    ? reviewer.getFirstName() + (reviewer.getLastName() != null ? " " + reviewer.getLastName() : "")
                    : reviewer.getUsername();
            application.setLastActionSummary("Marked " + request.getStatus() + " by " + reviewerName);
        } else if (actorUsername != null) {
            application.setLastActionSummary("Marked " + request.getStatus() + " by @" + actorUsername);
        } else {
            application.setLastActionSummary("Marked " + request.getStatus());
        }

        Application updated = applicationRepository.save(application);

        User user = updated.getCandidateProfile().getUser();
        String candidateName = (user.getFirstName() != null) ? user.getFirstName() : user.getUsername();
        candidateStatusNotification.notifyStatusChange(user.getEmail(), candidateName, updated.getJob().getTitle(), request.getStatus());

        if (FINAL_DECISION_STATUSES.contains(request.getStatus()) && previousStatus != request.getStatus()) {
            // Always resolve the candidate's User ID (never CandidateProfile ID) and isolate failures
            // so notification issues can never break or roll back the application status update.
            Long recipientUserId = user != null ? user.getId() : null;
            if (recipientUserId != null && notificationService != null) {
                String message = String.format(
                        "Your application status has been updated for \"%s\": %s.",
                        updated.getJob().getTitle(),
                        request.getStatus()
                );
                try {
                    notificationService.createNotification(recipientUserId, message, NotificationType.APPLICATION_STATUS_CHANGED);
                } catch (RuntimeException ex) {
                    log.warn("Failed to persist final-decision notification for application {} (user {}): {}",
                            updated.getId(), recipientUserId, ex.getMessage());
                }
            }
        }

        return mapToDto(updated);
    }

    @Override
    public ApplicationResponseDto withdrawApplication(Long applicationId) {
        String username = getAuthenticatedUsername();

        Application application = applicationRepository.findByIdWithDetails(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));

        if (!application.getCandidateProfile().getUser().getUsername().equals(username)) {
            throw new AccessDeniedException("You are not authorized to withdraw another candidate's application");
        }

        if (application.getStatus() == ApplicationStatus.HIRED) {
            throw new IllegalStateException("Cannot withdraw an application that has already been accepted/hired");
        }

        application.setStatus(ApplicationStatus.WITHDRAWN);
        application.setLastActionSummary("Withdrawn by candidate (@" + username + ")");
        Application updated = applicationRepository.save(application);

        return mapToDto(updated);
    }

    private ApplicationResponseDto mapToDto(Application a) {
        CandidateProfile profile = a.getCandidateProfile();
        User user = profile != null ? profile.getUser() : null;
        Job job = a.getJob();

        String fullName = (user != null && user.getFirstName() != null)
                ? user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "")
                : (user != null ? user.getUsername() : "Unknown");

        User reviewer = a.getReviewedBy();
        String reviewerFullName = (reviewer != null && reviewer.getFirstName() != null)
                ? reviewer.getFirstName() + (reviewer.getLastName() != null ? " " + reviewer.getLastName() : "")
                : (reviewer != null ? reviewer.getUsername() : null);
        String reviewerRole = (reviewer != null && reviewer.getRoles() != null && !reviewer.getRoles().isEmpty())
                ? reviewer.getRoles().iterator().next().getName().name().replace("ROLE_", "")
                : null;

        return ApplicationResponseDto.builder()
                .id(a.getId())
                .jobId(job != null ? job.getId() : null)
                .jobTitle(job != null ? job.getTitle() : null)
                .jobDepartment(job != null ? job.getDepartment() : null)
                .jobLocation(job != null ? job.getLocation() : null)
                .jobEmploymentType(job != null ? job.getEmploymentType() : null)
                .candidateId(profile != null ? profile.getId() : null)
                .candidateUsername(user != null ? user.getUsername() : null)
                .candidateFullName(fullName)
                .candidateEmail(user != null ? user.getEmail() : null)
                .candidateHeadline(profile != null ? profile.getHeadline() : null)
                .resumeFileName(profile != null ? profile.getResumeFileName() : null)
                .status(a.getStatus())
                .coverLetter(a.getCoverLetter())
                .recruiterNotes(a.getRecruiterNotes())
                .reviewedByUsername(reviewer != null ? reviewer.getUsername() : null)
                .reviewedByFullName(reviewerFullName)
                .reviewedByRole(reviewerRole)
                .lastActionSummary(a.getLastActionSummary())
                .appliedAt(a.getAppliedAt())
                .updatedAt(a.getUpdatedAt())
                .build();
    }

    private String getAuthenticatedUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new AccessDeniedException("User must be authenticated to perform this operation");
        }
        return auth.getName();
    }

    /** Returns the logged-in User only when they are a non-admin RECRUITER requiring job ownership scoping. */
    private User getCurrentStaffRecruiterIfScoped() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || userRepository == null) {
            return null;
        }
        boolean isAdmin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        boolean isRecruiter = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER"));
        if (isAdmin || !isRecruiter) {
            return null;
        }
        return userRepository.findByUsername(auth.getName()).orElse(null);
    }

    private boolean canRecruiterAccessJob(User recruiter, Job job) {
        if (job == null) {
            return false;
        }
        if (job.getCreatedBy() == null) {
            return true;
        }
        if (job.getCreatedBy().getId().equals(recruiter.getId())) {
            return true;
        }
        return job.getTeam() != null
                && job.getTeam().isApproved()
                && recruiterTeamService != null
                && recruiterTeamService.isApprovedMember(job.getTeam().getId(), recruiter.getId());
    }
}
