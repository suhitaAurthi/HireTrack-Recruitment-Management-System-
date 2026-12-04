package com.rms.service;

import com.rms.dto.InterviewFeedbackRequestDto;
import com.rms.dto.InterviewFeedbackResponseDto;
import com.rms.entity.Recommendation;

import java.util.List;

public interface InterviewFeedbackService {

    /** Submit new evaluation feedback for an interview and compute overall score. */
    InterviewFeedbackResponseDto submitFeedback(InterviewFeedbackRequestDto request);

    /** Update existing feedback scores, comments, and recommendation. */
    InterviewFeedbackResponseDto updateFeedback(Long feedbackId, InterviewFeedbackRequestDto request);

    /** Retrieve a feedback record by its ID. */
    InterviewFeedbackResponseDto getFeedbackById(Long feedbackId);

    /** Retrieve the feedback record associated with a specific interview. */
    InterviewFeedbackResponseDto getFeedbackByInterviewId(Long interviewId);

    /** Retrieve all feedback records across all interview rounds of an application. */
    List<InterviewFeedbackResponseDto> getFeedbackByApplicationId(Long applicationId);

    /** Retrieve all interview feedback records. */
    List<InterviewFeedbackResponseDto> getAllFeedback();

    /** Save or update only the hiring recommendation for an existing feedback record. */
    InterviewFeedbackResponseDto saveRecommendation(Long feedbackId, Recommendation recommendation);

    /**
     * Calculate overall score as the equal-weighted average of technical and communication scores:
     * (technicalScore + communicationScore) / 2.
     */
    double calculateOverallScore(Double technicalScore, Double communicationScore);
}
