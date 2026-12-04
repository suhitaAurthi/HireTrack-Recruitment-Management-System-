package com.rms.dto;

import com.rms.entity.InterviewMode;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Request body for scheduling or updating an interview.
 * applicationId is required when scheduling (checked in the service); on update it cannot be changed.
 * durationMinutes is optional and defaults to 60.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewRequestDto {

    private Long applicationId;

    /** Optional cross-check fields validated against the application when supplied. */
    private Long jobId;
    private Long candidateId;

    @NotNull(message = "Interviewer ID is required")
    private Long interviewerId;

    @NotNull(message = "Interview date and time is required")
    @Future(message = "Interview must be scheduled in the future")
    private LocalDateTime scheduledAt;

    @Min(value = 15, message = "Interview must be at least 15 minutes long")
    @Max(value = 480, message = "Interview cannot be longer than 480 minutes (8 hours)")
    private Integer durationMinutes;

    @NotNull(message = "Interview mode (ONLINE or ONSITE) is required")
    private InterviewMode mode;

    @Size(max = 150, message = "Location must not exceed 150 characters")
    private String location;

    @Size(max = 255, message = "Meeting link must not exceed 255 characters")
    @Pattern(regexp = "^(https?://\\S+)?$", message = "Meeting link must start with http:// or https://")
    private String meetingLink;
}
