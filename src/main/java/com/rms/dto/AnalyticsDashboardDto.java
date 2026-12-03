package com.rms.dto;

import lombok.*;

import java.util.List;
import java.util.Map;

/**
 * Aggregated recruitment metrics rendered on the analytics dashboard.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AnalyticsDashboardDto {

    private long totalJobs;
    private long totalApplications;
    private long totalInterviews;
    private long totalHires;

    /** Scheduled interviews occurring within the current week (Monday–Sunday). */
    private long interviewsThisWeek;

    /** Average overall score across completed interview feedback (0–100); null if none exist. */
    private Double averageInterviewScore;

    /** Number of completed interview evaluations contributing to averageInterviewScore. */
    private long completedEvaluationsCount;

    /** Applications grouped by job, sorted by application count descending. */
    private List<JobApplicationCountDto> applicationsPerJob;

    /** Hiring funnel: raw application counts ordered across every ApplicationStatus stage. */
    private Map<String, Long> hiringFunnel;

    /** True sequential hiring funnel with reached-stage counts and conversion percentages. */
    private HiringFunnelReportDto hiringFunnelReport;

    /** Interview breakdown across InterviewStatus values (SCHEDULED, COMPLETED, CANCELLED). */
    private Map<String, Long> interviewsByStatus;
}
