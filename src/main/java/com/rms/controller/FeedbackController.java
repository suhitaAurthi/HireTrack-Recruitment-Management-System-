package com.rms.controller;

import com.rms.dto.FeedbackFormDto;
import com.rms.dto.InterviewFeedbackRequestDto;
import com.rms.dto.InterviewFeedbackResponseDto;
import com.rms.entity.Application;
import com.rms.entity.CandidateProfile;
import com.rms.entity.Interview;
import com.rms.entity.Recommendation;
import com.rms.entity.User;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.InterviewRepository;
import com.rms.service.InterviewFeedbackService;
import com.rms.service.impl.InterviewFeedbackServiceImpl;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

/**
 * Controller handling interview evaluation forms, feedback submission, viewing, and updates.
 * Restricted to recruiters and administrators.
 */
@RestController
@RequestMapping("/api/feedback")
@RequiredArgsConstructor
public class FeedbackController {

    private final InterviewFeedbackService feedbackService;
    private final InterviewRepository interviewRepository;

    /**
     * 1. Display feedback form metadata for a specific interview.
     * Pre-populates candidate/job context and any existing feedback for view/update mode.
     */
    @GetMapping("/form")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<FeedbackFormDto> getFeedbackForm(@RequestParam Long interviewId) {
        Interview interview = interviewRepository.findById(interviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview not found with ID: " + interviewId));

        Application application = interview.getApplication();
        CandidateProfile profile = application != null ? application.getCandidateProfile() : null;
        User candidate = profile != null ? profile.getUser() : null;
        User interviewer = interview.getInterviewer();

        InterviewFeedbackResponseDto existingFeedback = null;
        try {
            existingFeedback = feedbackService.getFeedbackByInterviewId(interviewId);
        } catch (ResourceNotFoundException ignored) {
            // No feedback submitted yet; form opens in create mode.
        }

        FeedbackFormDto formDto = FeedbackFormDto.builder()
                .interviewId(interview.getId())
                .applicationId(application != null ? application.getId() : null)
                .candidateFullName(fullName(candidate))
                .candidateEmail(candidate != null ? candidate.getEmail() : null)
                .jobTitle(application != null && application.getJob() != null ? application.getJob().getTitle() : null)
                .interviewerFullName(fullName(interviewer))
                .scheduledAt(interview.getScheduledAt())
                .interviewStatus(interview.getStatus())
                .availableRecommendations(Arrays.asList(Recommendation.values()))
                .minScore(InterviewFeedbackServiceImpl.MIN_SCORE)
                .maxScore(InterviewFeedbackServiceImpl.MAX_SCORE)
                .existingFeedback(existingFeedback)
                .build();

        return ResponseEntity.ok(formDto);
    }

    /**
     * 2. Submit a new interview evaluation.
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFeedbackResponseDto> submitFeedback(
            @Valid @RequestBody InterviewFeedbackRequestDto request) {
        InterviewFeedbackResponseDto created = feedbackService.submitFeedback(request);
        return ResponseEntity.created(URI.create("/api/feedback/" + created.getId())).body(created);
    }

    /**
     * 3a. List all feedback records (optionally filtered by applicationId).
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<InterviewFeedbackResponseDto>> getAllFeedback(
            @RequestParam(required = false) Long applicationId) {
        if (applicationId != null) {
            return ResponseEntity.ok(feedbackService.getFeedbackByApplicationId(applicationId));
        }
        return ResponseEntity.ok(feedbackService.getAllFeedback());
    }

    /**
     * 3b. View feedback details by feedback ID.
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFeedbackResponseDto> getFeedbackById(@PathVariable Long id) {
        return ResponseEntity.ok(feedbackService.getFeedbackById(id));
    }

    /**
     * 3c. View feedback details by interview ID.
     */
    @GetMapping("/interview/{interviewId}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFeedbackResponseDto> getFeedbackByInterviewId(@PathVariable Long interviewId) {
        return ResponseEntity.ok(feedbackService.getFeedbackByInterviewId(interviewId));
    }

    /**
     * 4a. Update an existing feedback record where permitted (RECRUITER or ADMIN).
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFeedbackResponseDto> updateFeedback(
            @PathVariable Long id,
            @Valid @RequestBody InterviewFeedbackRequestDto request) {
        return ResponseEntity.ok(feedbackService.updateFeedback(id, request));
    }

    /**
     * 4b. Save or update only the hiring recommendation on an existing feedback record.
     */
    @PatchMapping("/{id}/recommendation")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFeedbackResponseDto> saveRecommendation(
            @PathVariable Long id,
            @RequestParam Recommendation recommendation) {
        return ResponseEntity.ok(feedbackService.saveRecommendation(id, recommendation));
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
}
