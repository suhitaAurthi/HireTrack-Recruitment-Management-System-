package com.rms.controller;

import com.rms.dto.AnalyticsDashboardDto;
import com.rms.dto.HiringFunnelReportDto;
import com.rms.service.AnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Controller for the Recruitment Analytics Dashboard.
 * Keeps all database queries and metric calculations inside AnalyticsService.
 */
@Controller
@RequiredArgsConstructor
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    /**
     * Serves the Analytics Dashboard frontend page at /analytics/dashboard.
     * Restricted to recruiters and administrators.
     */
    @GetMapping("/analytics/dashboard")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public String showDashboard() {
        return "forward:/analytics/dashboard.html";
    }

    /**
     * Returns all aggregated dashboard statistics as JSON for the frontend charts and KPI cards.
     */
    @GetMapping("/api/analytics/dashboard")
    @ResponseBody
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<AnalyticsDashboardDto> getDashboardAnalytics() {
        return ResponseEntity.ok(analyticsService.getDashboardAnalytics());
    }

    /**
     * Returns the true sequential hiring funnel report with stage conversion rates and transition rules.
     */
    @GetMapping("/api/analytics/funnel")
    @ResponseBody
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<HiringFunnelReportDto> getHiringFunnelReport() {
        return ResponseEntity.ok(analyticsService.getHiringFunnelReport());
    }
}
