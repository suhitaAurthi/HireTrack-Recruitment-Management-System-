package com.rms.service;

import com.rms.dto.JobRequestDto;
import com.rms.dto.JobResponseDto;
import com.rms.entity.JobStatus;

import java.util.List;
import java.util.Optional;

public interface JobService {

    /** New vacancies start as DRAFT (unpublished), owned by the creating recruiter. */
    JobResponseDto createJob(JobRequestDto request);

    /** Draft, closed and expired vacancies are only visible to the owner, approved team members, or administrators. */
    JobResponseDto getJobById(Long jobId);

    /** Vacancies that are PUBLISHED (active, published and within their application deadline). */
    List<JobResponseDto> getActiveJobs();

    /** Vacancies visible to the currently authenticated recruiter (own + approved teams) or administrator (all). */
    List<JobResponseDto> getAllJobs();

    /** Same as getAllJobs(), optionally filtered by DRAFT, PUBLISHED, CLOSED, or EXPIRED. */
    default List<JobResponseDto> getAllJobs(JobStatus statusFilter) {
        return getAllJobs();
    }

    /**
     * The open vacancies whose title contains the query, ignoring case.
     * The query is matched literally, so characters such as % or ( have no special meaning.
     * A blank query returns every open vacancy.
     */
    List<JobResponseDto> searchActiveJobs(String titleQuery);

    /**
     * Open vacancies matching every given condition. A null or blank condition is ignored.
     * Title matches part of the title; category, location and employment type must match
     * exactly, ignoring case.
     */
    List<JobResponseDto> searchActiveJobs(String titleQuery, String category, String location, String employmentType);

    JobResponseDto updateJob(Long jobId, JobRequestDto request);

    /** Makes an open vacancy visible to candidates. Closed or expired vacancies cannot be published. */
    JobResponseDto publishJob(Long jobId);

    /** Hides a vacancy from candidates. Existing applications are kept. */
    JobResponseDto unpublishJob(Long jobId);

    /** Stops a vacancy from taking applications. Existing applications are kept. */
    JobResponseDto closeJob(Long jobId);

    /** Opens a closed vacancy again. It stays unpublished until it is published. */
    JobResponseDto reopenJob(Long jobId);

    /** Assigns a vacancy to an approved recruiter team, or clears the team (null) to make it private. */
    default JobResponseDto assignTeam(Long jobId, Long teamId) {
        throw new UnsupportedOperationException("Team assignment is not configured");
    }

    /**
     * Deletes a vacancy. A vacancy that already has applications is closed instead,
     * so that candidates keep their application history.
     *
     * @return the closed vacancy, or empty when it was permanently deleted
     */
    Optional<JobResponseDto> deleteJob(Long jobId);
}
