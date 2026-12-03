package com.rms.dto;

import lombok.*;

import java.util.List;
import java.util.Map;

/**
 * Complete hiring funnel combining:
 * 1. True sequential reached-stage conversion counts (Applied -> Shortlisted -> Interview -> Selected),
 * 2. Terminal outcome counts (Rejected, Withdrawn), and
 * 3. Raw current-status counts across every ApplicationStatus.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HiringFunnelReportDto {

    /** Sequential funnel stages in pipeline order. */
    private List<HiringFunnelStageDto> stages;

    /** Applications whose current status is REJECTED (and % of total applications). */
    private long rejectedCount;
    private double rejectedPercentage;

    /** Applications whose current status is WITHDRAWN (and % of total applications). */
    private long withdrawnCount;
    private double withdrawnPercentage;

    /** Raw count of applications currently in each ApplicationStatus. */
    private Map<String, Long> statusCounts;

    /** Explicit documentation of the transition rules used to compute reached counts. */
    private List<String> transitionRules;
}
