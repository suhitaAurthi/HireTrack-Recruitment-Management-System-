package com.rms.dto;

import com.rms.entity.InterviewStatus;
import com.rms.entity.Recommendation;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Metadata payload for opening the interview evaluation / feedback form.
 * Includes existing feedback if the interview has already been evaluated.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FeedbackFormDto {

    private Long interviewId;
    private Long applicationId;
    private String candidateFullName;
    private String candidateEmail;
    private String jobTitle;
    private String interviewerFullName;
    private LocalDateTime scheduledAt;
    private InterviewStatus interviewStatus;

    private List<Recommendation> availableRecommendations;
    private Double minScore;
    private Double maxScore;

    /** Non-null when feedback was already submitted and is being viewed or edited. */
    private InterviewFeedbackResponseDto existingFeedback;
}
