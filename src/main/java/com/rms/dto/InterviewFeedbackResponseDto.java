package com.rms.dto;

import com.rms.entity.Recommendation;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewFeedbackResponseDto {

    private Long id;
    private Long interviewId;

    private Long applicationId;
    private Long jobId;
    private String jobTitle;
    private Long candidateId;
    private String candidateFullName;
    private String candidateEmail;

    private Long interviewerId;
    private String interviewerFullName;

    private Double technicalScore;
    private Double communicationScore;
    private Double overallScore;
    private String comments;
    private Recommendation recommendation;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
