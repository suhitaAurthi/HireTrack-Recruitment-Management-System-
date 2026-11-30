package com.rms.dto;

import com.rms.entity.InterviewMode;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Request body for scheduling or updating an interview.
 * applicationId is required when scheduling; on update it cannot be changed.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewRequestDto {

    private Long applicationId;

    @NotNull(message = "Interviewer ID is required")
    private Long interviewerId;

    @NotNull(message = "Interview date and time is required")
    @Future(message = "Interview must be scheduled in the future")
    private LocalDateTime scheduledAt;

    @NotNull(message = "Interview mode (ONLINE or ONSITE) is required")
    private InterviewMode mode;

    @Size(max = 150, message = "Location must not exceed 150 characters")
    private String location;

    @Size(max = 255, message = "Meeting link must not exceed 255 characters")
    private String meetingLink;
}
