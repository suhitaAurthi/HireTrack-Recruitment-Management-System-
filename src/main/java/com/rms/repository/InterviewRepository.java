package com.rms.repository;

import com.rms.entity.Interview;
import com.rms.entity.InterviewStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface InterviewRepository extends JpaRepository<Interview, Long> {

    /** All interviews (rounds) for one application, earliest first. */
    List<Interview> findByApplicationIdOrderByScheduledAtAsc(Long applicationId);

    /** All interviews assigned to an interviewer, earliest first. */
    List<Interview> findByInterviewerIdOrderByScheduledAtAsc(Long interviewerId);

    /** Interviews scheduled within a date/time range (inclusive). */
    List<Interview> findByScheduledAtBetweenOrderByScheduledAtAsc(LocalDateTime start, LocalDateTime end);

    /** An interviewer's interviews within a range - used to detect double-booking. */
    List<Interview> findByInterviewerIdAndScheduledAtBetween(Long interviewerId, LocalDateTime start, LocalDateTime end);

    /**
     * An interviewer's interviews with a given status that START within a range.
     * Used for overlap checking: the service passes a window wide enough to catch any
     * interview whose time range could overlap the proposed one, then checks exact overlap.
     */
    List<Interview> findByInterviewerIdAndStatusAndScheduledAtBetween(
            Long interviewerId, InterviewStatus status, LocalDateTime start, LocalDateTime end);

    /** Does the application still have another interview with this status (excluding one)? */
    boolean existsByApplicationIdAndStatusAndIdNot(Long applicationId, InterviewStatus status, Long excludeId);

    /** Future interviews with a given status (e.g. upcoming SCHEDULED ones), earliest first. */
    List<Interview> findByStatusAndScheduledAtAfterOrderByScheduledAtAsc(InterviewStatus status, LocalDateTime after);

    List<Interview> findByStatus(InterviewStatus status);

    /** Count by status - used by the analytics dashboard. */
    long countByStatus(InterviewStatus status);

    /** Count interviews with a given status within a date/time window (e.g. scheduled interviews this week). */
    long countByStatusAndScheduledAtBetween(InterviewStatus status, LocalDateTime start, LocalDateTime end);
}
