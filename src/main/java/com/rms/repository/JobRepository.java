package com.rms.repository;

import com.rms.entity.Job;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface JobRepository extends JpaRepository<Job, Long> {

    /** Vacancies that are open, published and not past their deadline on the given day, newest first. */
    @Query("""
            SELECT j FROM Job j
            WHERE j.active = true
              AND j.published = true
              AND (j.status IS NULL OR j.status = com.rms.entity.JobStatus.PUBLISHED)
              AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today)
            ORDER BY j.createdAt DESC
            """)
    List<Job> findOpenForApplications(@Param("today") LocalDate today);

    /** Automatically marks published vacancies with past deadlines as EXPIRED (never overwrites CLOSED). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Job j
            SET j.status = com.rms.entity.JobStatus.EXPIRED
            WHERE j.active = true
              AND j.published = true
              AND j.applicationDeadline IS NOT NULL
              AND j.applicationDeadline < :today
              AND (j.status IS NULL OR j.status = com.rms.entity.JobStatus.PUBLISHED)
            """)
    int expirePastDeadlineJobs(@Param("today") LocalDate today);

    /** Vacancies owned by a recruiter (when the recruiter has no approved teams). */
    List<Job> findByCreatedByIdOrderByCreatedAtDesc(Long createdById);

    /** Vacancies owned by a recruiter OR shared with one of their APPROVED teams. */
    @Query("""
            SELECT DISTINCT j FROM Job j
            LEFT JOIN FETCH j.createdBy cb
            LEFT JOIN FETCH j.team t
            WHERE (cb IS NOT NULL AND cb.id = :recruiterId)
               OR (t IS NOT NULL AND t.id IN :approvedTeamIds AND t.status = com.rms.entity.TeamStatus.APPROVED)
            ORDER BY j.createdAt DESC
            """)
    List<Job> findVisibleToRecruiter(
            @Param("recruiterId") Long recruiterId,
            @Param("approvedTeamIds") Collection<Long> approvedTeamIds);
}
