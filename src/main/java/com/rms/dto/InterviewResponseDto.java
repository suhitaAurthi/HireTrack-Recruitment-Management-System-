package com.rms.dto;

import com.rms.entity.InterviewMode;
import com.rms.entity.InterviewStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewResponseDto {

    private Long id;

    private Long applicationId;
    private Long jobId;
    private String jobTitle;
    private Long candidateId;
    private String candidateFullName;
    private String candidateEmail;

    private Long interviewerId;
    private String interviewerFullName;

    private LocalDateTime scheduledAt;
    private Integer durationMinutes;
    private LocalDateTime endsAt;
    private InterviewMode mode;
    private String location;
    private String meetingLink;
    private InterviewStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
