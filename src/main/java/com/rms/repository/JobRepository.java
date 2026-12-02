package com.rms.repository;

import com.rms.entity.Job;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface JobRepository extends JpaRepository<Job, Long> {

    /** Vacancies that are open, published and not past their deadline on the given day, newest first. */
    @Query("""
            SELECT j FROM Job j
            WHERE j.active = true
              AND j.published = true
              AND (j.applicationDeadline IS NULL OR j.applicationDeadline >= :today)
            ORDER BY j.createdAt DESC
            """)
    List<Job> findOpenForApplications(@Param("today") LocalDate today);
}
