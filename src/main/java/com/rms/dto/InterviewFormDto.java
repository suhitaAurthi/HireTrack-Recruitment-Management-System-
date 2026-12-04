package com.rms.dto;

import com.rms.entity.InterviewMode;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Form / metadata payload for opening the interview scheduling or editing UI dialog.
 * Scoped strictly to the currently logged-in recruiter and their approved teams.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewFormDto {

    private Long applicationId;
    private Long jobId;
    private String candidateFullName;
    private String jobTitle;

    /** Reflects the currently logged-in recruiter/admin so the form defaults to them. */
    private Long currentRecruiterId;
    private String currentRecruiterName;

    /** Eligible PUBLISHED vacancies owned by the current recruiter or their approved teams. */
    private List<InterviewVacancyOptionDto> eligibleVacancies;

    /** Eligible open applications belonging to the eligible vacancies above. */
    private List<InterviewCandidateOptionDto> eligibleCandidates;

    /** Available interview modes (ONLINE, ONSITE). */
    private List<InterviewMode> availableModes;

    /** Eligible interviewers (current recruiter + approved team members; all recruiters/admins for ADMIN). */
    private List<UserResponseDto> eligibleInterviewers;

    /** Default duration in minutes (60). */
    private Integer defaultDurationMinutes;

    /** Earliest selectable date-time recommendation (e.g. tomorrow). */
    private LocalDateTime recommendedDateTime;
}
