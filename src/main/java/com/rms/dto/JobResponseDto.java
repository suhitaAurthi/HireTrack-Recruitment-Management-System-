package com.rms.dto;

import com.rms.entity.JobStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JobResponseDto {

    private Long id;
    private String title;
    private String department;
    private String location;
    private String employmentType;
    private String description;
    private String requirements;
    private String category;
    private BigDecimal salaryMin;
    private BigDecimal salaryMax;
    private LocalDate applicationDeadline;
    private Integer openPositions;
    private String educationRequirement;
    private Integer minExperienceYears;
    private Set<String> requiredSkills;
    private Boolean active;
    private Boolean published;
    private JobStatus status;

    private Long createdById;
    private String createdByName;
    private Long teamId;
    private String teamName;

    private LocalDateTime createdAt;

    /** Display-formatted dates in DD/MM/YYYY for consistent frontend rendering. */
    private String postedDateFormatted;
    private String deadlineFormatted;
}
