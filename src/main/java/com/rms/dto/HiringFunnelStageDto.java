package com.rms.dto;

import lombok.*;

/**
 * One sequential stage in the true hiring funnel (Applied -> Shortlisted -> Interview -> Selected).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HiringFunnelStageDto {

    /** Human-readable funnel stage name (Applied, Shortlisted, Interview, Selected). */
    private String stage;

    /** Total applications that reached at least this stage (monotonically non-increasing). */
    private long reachedCount;

    /** Applications currently sitting in this stage's status right now. */
    private long currentStatusCount;

    /** Percentage of all applications that reached this stage (0.0 - 100.0). */
    private double percentageOfApplied;

    /** Stage-to-stage conversion rate from the immediately preceding stage (0.0 - 100.0). */
    private double conversionFromPrevious;
}
