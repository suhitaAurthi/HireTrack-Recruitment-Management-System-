package com.rms.dto;

import com.rms.entity.Recommendation;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Request body for submitting or updating interview feedback.
 * interviewId is required when submitting new feedback; on update it cannot be changed.
 * overallScore is calculated automatically as (technicalScore + communicationScore) / 2.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewFeedbackRequestDto {

    private Long interviewId;

    @NotNull(message = "Technical score is required")
    @DecimalMin(value = "0.0", message = "Technical score must be at least 0")
    @DecimalMax(value = "100.0", message = "Technical score must not exceed 100")
    private Double technicalScore;

    @NotNull(message = "Communication score is required")
    @DecimalMin(value = "0.0", message = "Communication score must be at least 0")
    @DecimalMax(value = "100.0", message = "Communication score must not exceed 100")
    private Double communicationScore;

    @Size(max = 3000, message = "Comments must not exceed 3000 characters")
    private String comments;

    @NotNull(message = "Recommendation (HIRE, HOLD, or REJECT) is required")
    private Recommendation recommendation;
}
