package com.rms.controller;

import com.rms.dto.InterviewFormDto;
import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.dto.UserResponseDto;
import com.rms.entity.Application;
import com.rms.entity.CandidateProfile;
import com.rms.entity.Interview;
import com.rms.entity.InterviewMode;
import com.rms.entity.Role;
import com.rms.entity.RoleType;
import com.rms.entity.User;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.UserRepository;
import com.rms.service.InterviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Controller handling interview scheduling, editing, cancellation, and retrieval.
 * Supports recruiter and admin interview lifecycle operations.
 */
@RestController
@RequestMapping("/api/interviews")
@RequiredArgsConstructor
public class InterviewController {

    private final InterviewService interviewService;
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;

    /**
     * 1. Displaying all interviews.
     * Optional filter by applicationId if provided.
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<InterviewResponseDto>> getAllInterviews(
            @RequestParam(required = false) Long applicationId) {
        if (applicationId != null) {
            return ResponseEntity.ok(interviewService.getInterviewsByApplication(applicationId));
        }
        return ResponseEntity.ok(interviewService.getAllInterviews());
    }

    /**
     * 2. Opening the interview scheduling form / metadata.
     * Pre-populates candidate and job information, eligible interviewers, and defaults.
     */
    @GetMapping("/form")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFormDto> getInterviewForm(
            @RequestParam(required = false) Long applicationId) {

        String candidateFullName = null;
        String jobTitle = null;

        if (applicationId != null) {
            Application application = applicationRepository.findByIdWithDetails(applicationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Application not found with ID: " + applicationId));
            jobTitle = application.getJob() != null ? application.getJob().getTitle() : null;
            CandidateProfile profile = application.getCandidateProfile();
            if (profile != null && profile.getUser() != null) {
                User u = profile.getUser();
                candidateFullName = (u.getFirstName() != null)
                        ? u.getFirstName() + (u.getLastName() != null ? " " + u.getLastName() : "")
                        : u.getUsername();
            }
        }

        List<UserResponseDto> eligibleInterviewers = userRepository.findAll().stream()
                .filter(User::isEnabled)
                .filter(u -> u.getRoles().stream()
                        .map(Role::getName)
                        .anyMatch(role -> role == RoleType.ROLE_RECRUITER || role == RoleType.ROLE_ADMIN))
                .map(this::mapUserToDto)
                .toList();

        InterviewFormDto formDto = InterviewFormDto.builder()
                .applicationId(applicationId)
                .candidateFullName(candidateFullName)
                .jobTitle(jobTitle)
                .availableModes(Arrays.asList(InterviewMode.ONLINE, InterviewMode.ONSITE))
                .eligibleInterviewers(eligibleInterviewers)
                .defaultDurationMinutes(Interview.DEFAULT_DURATION_MINUTES)
                .recommendedDateTime(LocalDateTime.now().plusDays(1).withMinute(0).withSecond(0).withNano(0))
                .build();

        return ResponseEntity.ok(formDto);
    }

    /**
     * 3. Saving a new interview.
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewResponseDto> saveInterview(
            @Valid @RequestBody InterviewRequestDto request) {
        InterviewResponseDto created = interviewService.scheduleInterview(request);
        return ResponseEntity.created(URI.create("/api/interviews/" + created.getId())).body(created);
    }

    /**
     * 4. Editing an existing interview.
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewResponseDto> updateInterview(
            @PathVariable Long id,
            @Valid @RequestBody InterviewRequestDto request) {
        return ResponseEntity.ok(interviewService.updateInterview(id, request));
    }

    /**
     * 5. Cancelling an interview.
     */
    @PutMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewResponseDto> cancelInterview(@PathVariable Long id) {
        return ResponseEntity.ok(interviewService.cancelInterview(id));
    }

    /**
     * 6. Viewing interview details.
     */
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<InterviewResponseDto> getInterviewById(@PathVariable Long id) {
        return ResponseEntity.ok(interviewService.getInterviewById(id));
    }

    /**
     * Helper to map User entity to UserResponseDto.
     */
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
}
