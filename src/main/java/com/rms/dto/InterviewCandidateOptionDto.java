package com.rms.dto;

import com.rms.entity.ApplicationStatus;
import lombok.*;

/**
 * Eligible applicant / application option shown in the Interview Scheduling form dropdown.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewCandidateOptionDto {

    private Long applicationId;
    private Long candidateId;
    private String candidateFullName;
    private String candidateEmail;
    private Long jobId;
    private String jobTitle;
    private ApplicationStatus applicationStatus;
}
