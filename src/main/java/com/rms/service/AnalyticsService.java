package com.rms.service;

import com.rms.dto.AnalyticsDashboardDto;
import com.rms.dto.HiringFunnelReportDto;
import com.rms.dto.JobApplicationCountDto;

import java.util.List;
import java.util.Map;

public interface AnalyticsService {

    /** Aggregate all recruitment dashboard statistics in a single DTO. */
    AnalyticsDashboardDto getDashboardAnalytics();

    long getTotalJobs();

    long getTotalApplications();

    long getTotalInterviews();

    long getTotalHires();

    List<JobApplicationCountDto> getApplicationsPerJob();

    /** Raw application counts grouped by current ApplicationStatus. */
    Map<String, Long> getHiringFunnel();

    /** True sequential hiring funnel with reached-stage counts, conversion rates, and status counts. */
    HiringFunnelReportDto getHiringFunnelReport();

    long getInterviewsThisWeek();

    Double getAverageInterviewScore();
}
