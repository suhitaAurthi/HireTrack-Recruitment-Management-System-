package com.rms.dto;

import com.rms.entity.JobStatus;
import lombok.*;

/**
 * Vacancy option shown in the Interview Scheduling form dropdown.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterviewVacancyOptionDto {

    private Long jobId;
    private String title;
    private String department;
    private String location;
    private JobStatus status;
    private String teamName;
    private String deadlineFormatted;
}
