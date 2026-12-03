package com.rms.dto;

import lombok.*;

/**
 * Aggregated application count for a single job vacancy.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JobApplicationCountDto {

    private Long jobId;
    private String jobTitle;
    private String department;
    private Boolean active;
    private long applicationCount;
}
