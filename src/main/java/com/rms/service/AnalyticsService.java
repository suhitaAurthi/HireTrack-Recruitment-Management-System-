package com.rms.service;

import com.rms.dto.AnalyticsDashboardDto;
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

    Map<String, Long> getHiringFunnel();

    long getInterviewsThisWeek();

    Double getAverageInterviewScore();
}
