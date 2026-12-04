package com.rms.controller;

import com.rms.dto.JobRankingResponseDto;
import com.rms.dto.JobResponseDto;
import com.rms.entity.Job;
import com.rms.repository.JobRepository;
import com.rms.service.JobService;
import com.rms.service.RankingService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller exposing candidate rankings per job vacancy.
 * Restricted to recruiters and administrators.
 */
@RestController
@RequestMapping("/api/rankings")
@RequiredArgsConstructor
public class RankingController {

    private final RankingService rankingService;
    private final JobRepository jobRepository;

    @Autowired(required = false)
    private JobService jobService;

    /**
     * Returns jobs visible to the logged-in recruiter (own + approved team) or admin (all)
     * for the ranking job selector dropdown.
     */
    @GetMapping("/jobs")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<JobResponseDto>> getJobsForRanking() {
        if (jobService != null) {
            return ResponseEntity.ok(jobService.getAllJobs());
        }
        List<JobResponseDto> jobs = jobRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(this::mapJobSummary)
                .toList();
        return ResponseEntity.ok(jobs);
    }

    /**
     * Returns ranked candidates (descending by average completed interview score)
     * and unscored applicants separately for a given job vacancy.
     */
    @GetMapping("/job/{jobId}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<JobRankingResponseDto> getJobRanking(@PathVariable Long jobId) {
        return ResponseEntity.ok(rankingService.getJobRanking(jobId));
    }

    private JobResponseDto mapJobSummary(Job job) {
        return JobResponseDto.builder()
                .id(job.getId())
                .title(job.getTitle())
                .department(job.getDepartment())
                .location(job.getLocation())
                .employmentType(job.getEmploymentType())
                .active(job.getActive())
                .createdAt(job.getCreatedAt())
                .build();
    }
}
