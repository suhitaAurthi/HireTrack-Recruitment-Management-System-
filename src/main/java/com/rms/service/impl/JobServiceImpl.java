package com.rms.service.impl;

import com.rms.dto.JobRequestDto;
import com.rms.dto.JobResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.pattern.flyweight.SkillFlyweightFactory;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.JobRepository;
import com.rms.repository.RecruiterTeamRepository;
import com.rms.repository.UserRepository;
import com.rms.service.JobService;
import com.rms.service.RecruiterTeamService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
public class JobServiceImpl implements JobService {

    private static final DateTimeFormatter DD_MM_YYYY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JobRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final SkillFlyweightFactory skillFlyweightFactory;
    private final UserRepository userRepository;
    private final RecruiterTeamRepository recruiterTeamRepository;
    private final RecruiterTeamService recruiterTeamService;

    @Autowired
    public JobServiceImpl(JobRepository jobRepository,
                          ApplicationRepository applicationRepository,
                          SkillFlyweightFactory skillFlyweightFactory,
                          UserRepository userRepository,
                          RecruiterTeamRepository recruiterTeamRepository,
                          RecruiterTeamService recruiterTeamService) {
        this.jobRepository = jobRepository;
        this.applicationRepository = applicationRepository;
        this.skillFlyweightFactory = skillFlyweightFactory;
        this.userRepository = userRepository;
        this.recruiterTeamRepository = recruiterTeamRepository;
        this.recruiterTeamService = recruiterTeamService;
    }

    /** Backwards-compatible constructor for isolated unit tests without team/user repositories. */
    public JobServiceImpl(JobRepository jobRepository,
                          ApplicationRepository applicationRepository,
                          SkillFlyweightFactory skillFlyweightFactory) {
        this(jobRepository, applicationRepository, skillFlyweightFactory, null, null, null);
    }

    @Override
    public JobResponseDto createJob(JobRequestDto request) {
        rejectPastDeadline(request.getApplicationDeadline());

        User currentUser = getCurrentUserIfAvailable();

        Job job = new Job();
        job.setActive(true);
        job.setPublished(false);
        job.setStatus(JobStatus.DRAFT);
        job.setCreatedBy(currentUser);
        applyRequest(job, request, currentUser);

        return mapToDto(jobRepository.save(job));
    }

    @Override
    public JobResponseDto getJobById(Long jobId) {
        Job job = findJob(jobId);
        if (job.syncExpirationIfNeeded()) {
            Job saved = jobRepository.save(job);
            if (saved != null) {
                job = saved;
            }
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && hasAuthority(auth, "ROLE_RECRUITER") && !isAdmin(auth)) {
            ensureRecruiterAuthorizedForJob(job);
            return mapToDto(job);
        }

        if (job.isVisibleToCandidates()) {
            return mapToDto(job);
        }

        // Non-public vacancy (DRAFT, CLOSED, or EXPIRED): only authorized staff may view it.
        if (!canManageJobs()) {
            throw jobNotFound(jobId);
        }
        ensureRecruiterAuthorizedForJob(job);
        return mapToDto(job);
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobResponseDto> getActiveJobs() {
        return searchActiveJobs(null);
    }

    @Override
    public List<JobResponseDto> getAllJobs() {
        return getAllJobs(null);
    }

    @Override
    public List<JobResponseDto> getAllJobs(JobStatus statusFilter) {
        // Ensure any published vacancies whose deadline has passed are marked EXPIRED in the DB.
        jobRepository.expirePastDeadlineJobs(LocalDate.now());

        List<Job> visibleJobs = loadManageableJobsForCurrentUser();

        return visibleJobs.stream()
                .peek(job -> {
                    if (job.syncExpirationIfNeeded()) {
                        jobRepository.save(job);
                    }
                })
                .filter(job -> statusFilter == null || job.getEffectiveStatus() == statusFilter)
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobResponseDto> searchActiveJobs(String titleQuery) {
        return searchActiveJobs(titleQuery, null, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<JobResponseDto> searchActiveJobs(String titleQuery, String category, String location,
                                                 String employmentType) {
        String titleNeedle = normalizeFilter(titleQuery);
        String categoryWanted = normalizeFilter(category);
        String locationWanted = normalizeFilter(location);
        String typeWanted = normalizeFilter(employmentType);

        return jobRepository.findOpenForApplications(LocalDate.now())
                .stream()
                .filter(Job::isVisibleToCandidates)
                .filter(job -> titleNeedle == null
                        || job.getTitle().toLowerCase(Locale.ROOT).contains(titleNeedle.toLowerCase(Locale.ROOT)))
                .filter(job -> matchesExactly(job.getCategory(), categoryWanted))
                .filter(job -> matchesExactly(job.getLocation(), locationWanted))
                .filter(job -> matchesExactly(job.getEmploymentType(), typeWanted))
                .map(this::mapToDto)
                .toList();
    }

    @Override
    public JobResponseDto updateJob(Long jobId, JobRequestDto request) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);

        boolean deadlineChanged = !Objects.equals(job.getApplicationDeadline(), request.getApplicationDeadline());
        if (deadlineChanged) {
            rejectPastDeadline(request.getApplicationDeadline());
        }

        User currentUser = getCurrentUserIfAvailable();
        applyRequest(job, request, currentUser);

        // If an expired vacancy gets a new valid future deadline, keep it in DRAFT or PUBLISHED cleanly.
        if (job.getEffectiveStatus() == JobStatus.EXPIRED && !job.isDeadlinePassed() && Boolean.TRUE.equals(job.getActive())) {
            job.setStatus(Boolean.TRUE.equals(job.getPublished()) ? JobStatus.PUBLISHED : JobStatus.DRAFT);
        } else {
            job.syncExpirationIfNeeded();
        }

        return mapToDto(jobRepository.save(job));
    }

    @Override
    public JobResponseDto publishJob(Long jobId) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);

        if (!Boolean.TRUE.equals(job.getActive()) || job.getStatus() == JobStatus.CLOSED) {
            throw new InvalidRequestException("A closed vacancy cannot be published");
        }
        if (job.isDeadlinePassed()) {
            job.syncExpirationIfNeeded();
            throw new InvalidRequestException("Set a new application deadline before publishing this vacancy");
        }
        job.setPublished(true);
        job.setStatus(JobStatus.PUBLISHED);

        return mapToDto(jobRepository.save(job));
    }

    @Override
    public JobResponseDto unpublishJob(Long jobId) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);

        if (job.getEffectiveStatus() == JobStatus.CLOSED) {
            throw new InvalidRequestException("A closed vacancy cannot be unpublished");
        }
        job.setPublished(false);
        job.setStatus(JobStatus.DRAFT);

        return mapToDto(jobRepository.save(job));
    }

    @Override
    public JobResponseDto closeJob(Long jobId) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);
        return close(job);
    }

    @Override
    public JobResponseDto reopenJob(Long jobId) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);

        JobStatus currentStatus = job.getEffectiveStatus();
        if (currentStatus != JobStatus.CLOSED && currentStatus != JobStatus.EXPIRED) {
            throw new InvalidRequestException("Only a closed or expired vacancy can be reopened");
        }
        job.setActive(true);
        // Left as DRAFT so the recruiter can verify details / update deadline before publishing again.
        job.setPublished(false);
        job.setStatus(JobStatus.DRAFT);

        return mapToDto(jobRepository.save(job));
    }

    @Override
    public JobResponseDto assignTeam(Long jobId, Long teamId) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);

        User currentUser = getCurrentUserIfAvailable();
        if (teamId == null) {
            job.setTeam(null);
        } else {
            job.setTeam(resolveAuthorizedTeam(teamId, currentUser));
        }

        return mapToDto(jobRepository.save(job));
    }

    @Override
    public Optional<JobResponseDto> deleteJob(Long jobId) {
        Job job = findJob(jobId);
        ensureRecruiterAuthorizedForJob(job);

        if (applicationRepository.existsByJobId(jobId)) {
            return Optional.of(close(job));
        }

        jobRepository.delete(job);
        return Optional.empty();
    }

    // --------------------------------------------------- ownership & team auth

    private List<Job> loadManageableJobsForCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || isAdmin(auth) || userRepository == null) {
            return jobRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"));
        }

        User currentUser = userRepository.findByUsername(auth.getName()).orElse(null);
        if (currentUser == null) {
            return List.of();
        }

        Set<Long> approvedTeamIds = recruiterTeamService != null
                ? recruiterTeamService.getApprovedTeamIds(currentUser.getId())
                : Collections.emptySet();

        if (approvedTeamIds.isEmpty()) {
            return jobRepository.findByCreatedByIdOrderByCreatedAtDesc(currentUser.getId());
        }
        return jobRepository.findVisibleToRecruiter(currentUser.getId(), approvedTeamIds);
    }

    private void ensureRecruiterAuthorizedForJob(Job job) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || isAdmin(auth) || userRepository == null) {
            return;
        }
        if (!hasAuthority(auth, "ROLE_RECRUITER")) {
            throw new AccessDeniedException("You do not have permission to manage this vacancy");
        }

        User currentUser = userRepository.findByUsername(auth.getName()).orElse(null);
        if (currentUser == null) {
            throw new AccessDeniedException("Authenticated recruiter account not found");
        }

        if (job.getCreatedBy() != null && job.getCreatedBy().getId().equals(currentUser.getId())) {
            return;
        }

        if (job.getTeam() != null
                && job.getTeam().isApproved()
                && recruiterTeamService != null
                && recruiterTeamService.isApprovedMember(job.getTeam().getId(), currentUser.getId())) {
            return;
        }

        throw new AccessDeniedException("You do not have permission to access or modify another recruiter's vacancy");
    }

    private RecruiterTeam resolveAuthorizedTeam(Long teamId, User currentUser) {
        if (teamId == null) {
            return null;
        }
        if (recruiterTeamRepository == null) {
            return null;
        }
        RecruiterTeam team = recruiterTeamRepository.findById(teamId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter team not found with ID: " + teamId));

        if (!team.isApproved()) {
            throw new InvalidRequestException("Vacancies can only be shared with an admin-approved team");
        }
        if (currentUser != null && !isAdminUser(currentUser)) {
            boolean member = recruiterTeamService != null
                    && recruiterTeamService.isApprovedMember(team.getId(), currentUser.getId());
            if (!member) {
                throw new AccessDeniedException("You can only share vacancies with an approved team you belong to");
            }
        }
        return team;
    }

    // ---------------------------------------------------------------- helpers

    private JobResponseDto close(Job job) {
        job.setActive(false);
        job.setStatus(JobStatus.CLOSED);
        return mapToDto(jobRepository.save(job));
    }

    private Job findJob(Long jobId) {
        return jobRepository.findById(jobId)
                .orElseThrow(() -> jobNotFound(jobId));
    }

    private ResourceNotFoundException jobNotFound(Long jobId) {
        return new ResourceNotFoundException("Job vacancy not found with ID: " + jobId);
    }

    private void rejectPastDeadline(LocalDate deadline) {
        if (deadline != null && deadline.isBefore(LocalDate.now())) {
            throw new InvalidRequestException("Application deadline cannot be in the past");
        }
    }

    private boolean canManageJobs() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && (hasAuthority(auth, "ROLE_RECRUITER") || hasAuthority(auth, "ROLE_ADMIN"));
    }

    private boolean isAdmin(Authentication auth) {
        return hasAuthority(auth, "ROLE_ADMIN");
    }

    private static boolean hasAuthority(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role));
    }

    private static boolean isAdminUser(User user) {
        return user.getRoles() != null && user.getRoles().stream()
                .anyMatch(r -> r.getName() == RoleType.ROLE_ADMIN);
    }

    private User getCurrentUserIfAvailable() {
        if (userRepository == null) {
            return null;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        return userRepository.findByUsername(auth.getName()).orElse(null);
    }

    private String normalizeFilter(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private boolean matchesExactly(String actual, String wanted) {
        return wanted == null || (actual != null && actual.trim().equalsIgnoreCase(wanted));
    }

    private void applyRequest(Job job, JobRequestDto request, User currentUser) {
        job.setTitle(request.getTitle().trim());
        job.setDepartment(request.getDepartment().trim());
        job.setLocation(request.getLocation().trim());
        job.setEmploymentType(request.getEmploymentType().trim());
        job.setDescription(request.getDescription().trim());
        job.setRequirements(trimToNull(request.getRequirements()));
        job.setCategory(trimToNull(request.getCategory()));
        job.setSalaryMin(request.getSalaryMin());
        job.setSalaryMax(request.getSalaryMax());
        job.setApplicationDeadline(request.getApplicationDeadline());
        job.setOpenPositions(request.getOpenPositions() != null ? request.getOpenPositions() : 1);
        job.setEducationRequirement(trimToNull(request.getEducationRequirement()));
        job.setMinExperienceYears(request.getMinExperienceYears());
        job.setRequiredSkills(normalizeSkills(request.getRequiredSkills()));
        if (recruiterTeamRepository != null) {
            job.setTeam(resolveAuthorizedTeam(request.getTeamId(), currentUser));
        }
    }

    private Set<String> normalizeSkills(Set<String> skills) {
        if (skills == null) {
            return new HashSet<>();
        }
        return skills.stream()
                .map(s -> skillFlyweightFactory.getSkill(s).getCanonicalName())
                .collect(Collectors.toCollection(HashSet::new));
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String fullName(User user) {
        if (user == null) return null;
        if (user.getFirstName() != null) {
            return user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "");
        }
        return user.getUsername();
    }

    private JobResponseDto mapToDto(Job job) {
        JobStatus effectiveStatus = job.getEffectiveStatus();
        User creator = job.getCreatedBy();
        RecruiterTeam team = job.getTeam();

        return JobResponseDto.builder()
                .id(job.getId())
                .title(job.getTitle())
                .department(job.getDepartment())
                .location(job.getLocation())
                .employmentType(job.getEmploymentType())
                .description(job.getDescription())
                .requirements(job.getRequirements())
                .category(job.getCategory())
                .salaryMin(job.getSalaryMin())
                .salaryMax(job.getSalaryMax())
                .applicationDeadline(job.getApplicationDeadline())
                .openPositions(job.getOpenPositions())
                .educationRequirement(job.getEducationRequirement())
                .minExperienceYears(job.getMinExperienceYears())
                .requiredSkills(new HashSet<>(job.getRequiredSkills()))
                .active(job.getActive())
                .published(job.getPublished())
                .status(effectiveStatus)
                .createdById(creator != null ? creator.getId() : null)
                .createdByName(fullName(creator))
                .teamId(team != null ? team.getId() : null)
                .teamName(team != null ? team.getName() : null)
                .createdAt(job.getCreatedAt())
                .postedDateFormatted(job.getCreatedAt() != null ? job.getCreatedAt().toLocalDate().format(DD_MM_YYYY) : null)
                .deadlineFormatted(job.getApplicationDeadline() != null ? job.getApplicationDeadline().format(DD_MM_YYYY) : null)
                .build();
    }
}
