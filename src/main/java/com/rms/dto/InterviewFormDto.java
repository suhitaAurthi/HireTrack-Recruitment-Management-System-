package com.rms.dto;

import com.rms.entity.InterviewMode;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Form / metadata payload for opening the interview scheduling or editing UI dialog.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewFormDto {

    private Long applicationId;
    private String candidateFullName;
    private String jobTitle;

    /** Available interview modes (ONLINE, ONSITE). */
    private List<InterviewMode> availableModes;

    /** Eligible interviewers available for selection. */
    private List<UserResponseDto> eligibleInterviewers;

    /** Default duration in minutes (60). */
    private Integer defaultDurationMinutes;

    /** Earliest selectable date-time recommendation (e.g. tomorrow). */
    private LocalDateTime recommendedDateTime;
}
