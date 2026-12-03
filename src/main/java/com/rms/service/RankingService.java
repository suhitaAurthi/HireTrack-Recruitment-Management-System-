package com.rms.service;

import com.rms.dto.CandidateRankingDto;
import com.rms.dto.JobRankingResponseDto;

import java.util.List;

public interface RankingService {

    /**
     * Rank all candidates for the selected job.
     * Separates scored candidates (sorted descending by average completed interview score)
     * from unscored applicants (who have no completed feedback yet).
     */
    JobRankingResponseDto getJobRanking(Long jobId);

    /**
     * Return only the ranked (scored) candidates for a job in descending order of average score.
     */
    List<CandidateRankingDto> getRankedCandidatesForJob(Long jobId);
}
