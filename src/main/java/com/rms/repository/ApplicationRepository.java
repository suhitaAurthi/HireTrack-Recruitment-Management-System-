package com.rms.repository;

import com.rms.entity.Application;
import com.rms.entity.ApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ApplicationRepository extends JpaRepository<Application, Long> {

    boolean existsByCandidateProfileIdAndJobId(Long candidateProfileId, Long jobId);

    boolean existsByJobId(Long jobId);

    List<Application> findByCandidateProfileIdOrderByAppliedAtDesc(Long candidateProfileId);

    List<Application> findByJobIdOrderByAppliedAtDesc(Long jobId);

    @Query("SELECT a FROM Application a JOIN FETCH a.job j LEFT JOIN FETCH j.createdBy LEFT JOIN FETCH j.team JOIN FETCH a.candidateProfile cp JOIN FETCH cp.user LEFT JOIN FETCH a.reviewedBy WHERE a.id = :id")
    Optional<Application> findByIdWithDetails(@Param("id") Long id);

    @Query("SELECT a FROM Application a JOIN FETCH a.job j LEFT JOIN FETCH j.createdBy LEFT JOIN FETCH j.team JOIN FETCH a.candidateProfile cp JOIN FETCH cp.user LEFT JOIN FETCH a.reviewedBy ORDER BY a.appliedAt DESC")
    List<Application> findAllWithDetails();

    @Query("SELECT a FROM Application a JOIN FETCH a.job LEFT JOIN FETCH a.reviewedBy WHERE a.candidateProfile.id = :candidateProfileId ORDER BY a.appliedAt DESC")
    List<Application> findByCandidateProfileIdWithJob(@Param("candidateProfileId") Long candidateProfileId);

    @Query("SELECT a FROM Application a JOIN FETCH a.candidateProfile cp JOIN FETCH cp.user LEFT JOIN FETCH a.reviewedBy WHERE a.job.id = :jobId ORDER BY a.appliedAt DESC")
    List<Application> findByJobIdWithCandidate(@Param("jobId") Long jobId);

    /** Count applications with a specific status (e.g. HIRED) for analytics. */
    long countByStatus(ApplicationStatus status);

    /** Hiring funnel aggregation: counts applications grouped by ApplicationStatus. */
    @Query("SELECT a.status, COUNT(a) FROM Application a GROUP BY a.status")
    List<Object[]> countApplicationsByStatus();

    /** Applications per job aggregation: groups applications by job ID. */
    @Query("SELECT a.job.id, COUNT(a) FROM Application a GROUP BY a.job.id")
    List<Object[]> countApplicationsGroupedByJobId();
}
