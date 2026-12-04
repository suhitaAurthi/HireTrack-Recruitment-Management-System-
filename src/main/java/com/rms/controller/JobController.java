package com.rms.controller;

import com.rms.dto.JobRequestDto;
import com.rms.dto.JobResponseDto;
import com.rms.entity.JobStatus;
import com.rms.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    /**
     * Open vacancies. Optional filters, all combined:
     * ?q= (part of the title), ?category=, ?location= and ?employmentType= (exact, ignoring case).
     */
    @GetMapping("/active")
    public ResponseEntity<List<JobResponseDto>> getActiveJobs(
            @RequestParam(name = "q", required = false) String titleQuery,
            @RequestParam(name = "category", required = false) String category,
            @RequestParam(name = "location", required = false) String location,
            @RequestParam(name = "employmentType", required = false) String employmentType) {
        return ResponseEntity.ok(jobService.searchActiveJobs(titleQuery, category, location, employmentType));
    }

    /**
     * Vacancies visible to the logged-in recruiter (own + approved team) or admin (all).
     * Optional ?status= filter supports DRAFT, PUBLISHED, CLOSED, EXPIRED.
     */
    @GetMapping("/manage")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<JobResponseDto>> getAllJobs(
            @RequestParam(name = "status", required = false) JobStatus status) {
        if (status != null) {
            return ResponseEntity.ok(jobService.getAllJobs(status));
        }
        return ResponseEntity.ok(jobService.getAllJobs());
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<JobResponseDto> getJobById(@PathVariable Long id) {
        return ResponseEntity.ok(jobService.getJobById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> createJob(@Valid @RequestBody JobRequestDto request) {
        JobResponseDto created = jobService.createJob(request);
        return ResponseEntity.created(URI.create("/api/jobs/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> updateJob(@PathVariable Long id,
                                                    @Valid @RequestBody JobRequestDto request) {
        return ResponseEntity.ok(jobService.updateJob(id, request));
    }

    @PutMapping("/{id}/publish")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> publishJob(@PathVariable Long id) {
        return ResponseEntity.ok(jobService.publishJob(id));
    }

    @PutMapping("/{id}/unpublish")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> unpublishJob(@PathVariable Long id) {
        return ResponseEntity.ok(jobService.unpublishJob(id));
    }

    @PutMapping("/{id}/close")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> closeJob(@PathVariable Long id) {
        return ResponseEntity.ok(jobService.closeJob(id));
    }

    @PutMapping("/{id}/reopen")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> reopenJob(@PathVariable Long id) {
        return ResponseEntity.ok(jobService.reopenJob(id));
    }

    /** Shares a vacancy with an admin-approved team (or makes it private when teamId is null). */
    @PutMapping("/{id}/team")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> assignTeam(
            @PathVariable Long id,
            @RequestBody(required = false) java.util.Map<String, Long> body) {
        Long teamId = (body != null) ? body.get("teamId") : null;
        return ResponseEntity.ok(jobService.assignTeam(id, teamId));
    }

    /** 204 when the vacancy was deleted; 200 with the vacancy when it was closed instead. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobResponseDto> deleteJob(@PathVariable Long id) {
        return jobService.deleteJob(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
