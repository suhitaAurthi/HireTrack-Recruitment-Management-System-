package com.rms.repository;

import com.rms.entity.InterviewFeedback;
import com.rms.entity.InterviewStatus;
import com.rms.entity.Recommendation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InterviewFeedbackRepository extends JpaRepository<InterviewFeedback, Long> {

    /** Feedback for one interview (at most one, due to the One-to-One mapping). */
    Optional<InterviewFeedback> findByInterviewId(Long interviewId);

    /** Prevents submitting a second feedback for the same interview. */
    boolean existsByInterviewId(Long interviewId);

    /** All feedback for every interview round of one application. */
    List<InterviewFeedback> findByInterviewApplicationId(Long applicationId);

    /** All feedback for interviews of a given job with a specific interview status (e.g. COMPLETED). */
    List<InterviewFeedback> findByInterviewApplicationJobIdAndInterviewStatus(Long jobId, InterviewStatus status);

    List<InterviewFeedback> findByRecommendation(Recommendation recommendation);

    /** Average overall score across feedback belonging to interviews with the given status (e.g. COMPLETED). */
    @Query("SELECT AVG(f.overallScore) FROM InterviewFeedback f WHERE f.interview.status = :status")
    Double findAverageOverallScoreByInterviewStatus(@Param("status") InterviewStatus status);

    /** Count feedback records belonging to interviews with the given status. */
    long countByInterviewStatus(InterviewStatus status);
}
