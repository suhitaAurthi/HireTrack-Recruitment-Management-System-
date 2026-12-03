package com.rms.dto;

import com.rms.entity.ApplicationStatus;
import com.rms.entity.Recommendation;
import lombok.*;

/**
 * Ranking row for a single applicant on a specific job.
 * For unscored applicants (no completed interview feedback yet), rank, averageScore,
 * averageTechnicalScore, averageCommunicationScore, and recommendation remain null
 * rather than being treated as zero.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CandidateRankingDto {

    /** 1-based ranking position; null for unscored candidates. */
    private Integer rank;

    private Long applicationId;
    private Long candidateId;
    private String candidateName;
    private String candidateEmail;

    private Long jobId;
    private String jobTitle;

    private ApplicationStatus applicationStatus;

    /** Average overall score across completed interview evaluations (0-100); null if unscored. */
    private Double averageScore;
    private Double averageTechnicalScore;
    private Double averageCommunicationScore;

    /** Number of completed interview evaluations averaged into the score. */
    private int evaluationCount;

    /** Latest hiring recommendation (HIRE, HOLD, REJECT); null if unscored. */
    private Recommendation recommendation;
}
