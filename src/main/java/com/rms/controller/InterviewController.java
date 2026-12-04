package com.rms.controller;

import com.rms.dto.InterviewFormDto;
import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;
import com.rms.service.InterviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

/**
 * Controller handling interview scheduling, editing, cancellation, form metadata, and retrieval.
 * All resource-level ownership and team-scope checks are enforced in InterviewService.
 */
@RestController
@RequestMapping("/api/interviews")
@RequiredArgsConstructor
public class InterviewController {

    private final InterviewService interviewService;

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
     * Returns recruiter-scoped eligible vacancies, eligible candidates, and authorized interviewers.
     */
    @GetMapping("/form")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewFormDto> getInterviewForm(
            @RequestParam(required = false) Long applicationId,
            @RequestParam(required = false) Long jobId) {
        return ResponseEntity.ok(interviewService.getInterviewFormMetadata(applicationId, jobId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewResponseDto> saveInterview(
            @Valid @RequestBody InterviewRequestDto request) {
        InterviewResponseDto created = interviewService.scheduleInterview(request);
        return ResponseEntity.created(URI.create("/api/interviews/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewResponseDto> updateInterview(
            @PathVariable Long id,
            @Valid @RequestBody InterviewRequestDto request) {
        return ResponseEntity.ok(interviewService.updateInterview(id, request));
    }

    @PutMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<InterviewResponseDto> cancelInterview(@PathVariable Long id) {
        return ResponseEntity.ok(interviewService.cancelInterview(id));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<InterviewResponseDto> getInterviewById(@PathVariable Long id) {
        return ResponseEntity.ok(interviewService.getInterviewById(id));
    }
}
