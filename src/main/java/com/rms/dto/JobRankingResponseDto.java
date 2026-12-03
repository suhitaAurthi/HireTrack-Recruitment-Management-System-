package com.rms.dto;

import lombok.*;

import java.util.List;

/**
 * Full ranking report for a single job vacancy.
 * Separates ranked (evaluated) candidates from unscored applicants so missing
 * feedback is never treated as a zero score.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JobRankingResponseDto {

    private Long jobId;
    private String jobTitle;
    private String jobDepartment;
    private Boolean jobActive;

    private int totalApplicants;
    private int rankedCount;
    private int unscoredCount;

    /** Highest average score among ranked candidates; null if none are ranked yet. */
    private Double highestScore;

    /** Mean score across all ranked candidates; null if none are ranked yet. */
    private Double averageJobScore;

    /** Candidates with completed interview evaluations, sorted descending by averageScore. */
    private List<CandidateRankingDto> rankedCandidates;

    /** Applicants for this job who have no completed interview feedback yet. */
    private List<CandidateRankingDto> unscoredCandidates;
}
