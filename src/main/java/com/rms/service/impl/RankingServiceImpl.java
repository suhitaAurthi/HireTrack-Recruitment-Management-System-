package com.rms.service.impl;

import com.rms.dto.CandidateRankingDto;
import com.rms.dto.JobRankingResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.JobRepository;
import com.rms.service.RankingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Ranks candidates applying for a specific job based on their average
 * completed interview evaluation scores.
 *
 * Rules enforced:
 * 1. Only considers candidates belonging to the selected job.
 * 2. Computes average score strictly from COMPLETED interview evaluations.
 * 3. Sorts scored candidates in descending order of average score (using standard
 *    competition ranking for ties, e.g. 1, 2, 2, 4).
 * 4. Separates candidates without completed feedback into unscoredCandidates so
 *    missing feedback is never treated as a score of zero.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RankingServiceImpl implements RankingService {

    private final JobRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final InterviewFeedbackRepository interviewFeedbackRepository;

    @Override
    public JobRankingResponseDto getJobRanking(Long jobId) {
        if (jobId == null) {
            throw new InvalidRequestException("Job ID is required to rank candidates");
        }

        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job vacancy not found with ID: " + jobId));

        // Rule 1: only consider applications belonging to the selected job.
        List<Application> applications = applicationRepository.findByJobIdWithCandidate(jobId);

        // Rule 2: only consider feedback from COMPLETED interviews belonging to this job.
        List<InterviewFeedback> completedFeedbacks = interviewFeedbackRepository
                .findByInterviewApplicationJobIdAndInterviewStatus(jobId, InterviewStatus.COMPLETED);

        Map<Long, List<InterviewFeedback>> feedbackByApplication = completedFeedbacks.stream()
                .filter(fb -> fb.getInterview() != null
                        && fb.getInterview().getStatus() == InterviewStatus.COMPLETED
                        && fb.getInterview().getApplication() != null
                        && fb.getOverallScore() != null)
                .collect(Collectors.groupingBy(fb -> fb.getInterview().getApplication().getId()));

        List<CandidateRankingDto> scored = new ArrayList<>();
        List<CandidateRankingDto> unscored = new ArrayList<>();

        for (Application application : applications) {
            List<InterviewFeedback> appFeedbacks = feedbackByApplication.getOrDefault(application.getId(), List.of());

            if (appFeedbacks.isEmpty()) {
                // Rules 4 & 5: keep unscored applicants separate with null score/rank (never 0).
                unscored.add(buildUnscoredRow(application, job));
            } else {
                scored.add(buildScoredRow(application, job, appFeedbacks));
            }
        }

        // Rule 3: sort descending by average score, then technical score, then name for stability.
        scored.sort(Comparator
                .comparing(CandidateRankingDto::getAverageScore, Comparator.reverseOrder())
                .thenComparing(CandidateRankingDto::getAverageTechnicalScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(CandidateRankingDto::getCandidateName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));

        // Assign 1-based ranking positions (standard competition ranking for ties).
        for (int i = 0; i < scored.size(); i++) {
            if (i > 0 && scored.get(i).getAverageScore().equals(scored.get(i - 1).getAverageScore())) {
                scored.get(i).setRank(scored.get(i - 1).getRank());
            } else {
                scored.get(i).setRank(i + 1);
            }
        }

        unscored.sort(Comparator.comparing(
                CandidateRankingDto::getCandidateName,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));

        Double highestScore = scored.isEmpty() ? null : scored.get(0).getAverageScore();
        Double averageJobScore = scored.isEmpty() ? null : round2(
                scored.stream().mapToDouble(CandidateRankingDto::getAverageScore).average().orElse(0.0));

        return JobRankingResponseDto.builder()
                .jobId(job.getId())
                .jobTitle(job.getTitle())
                .jobDepartment(job.getDepartment())
                .jobActive(job.getActive())
                .totalApplicants(applications.size())
                .rankedCount(scored.size())
                .unscoredCount(unscored.size())
                .highestScore(highestScore)
                .averageJobScore(averageJobScore)
                .rankedCandidates(scored)
                .unscoredCandidates(unscored)
                .build();
    }

    @Override
    public List<CandidateRankingDto> getRankedCandidatesForJob(Long jobId) {
        return getJobRanking(jobId).getRankedCandidates();
    }

    // ---------------------------------------------------------------- helpers

    private CandidateRankingDto buildScoredRow(Application application, Job job, List<InterviewFeedback> feedbacks) {
        double avgOverall = round2(feedbacks.stream()
                .mapToDouble(InterviewFeedback::getOverallScore)
                .average()
                .orElse(0.0));

        double avgTechnical = round2(feedbacks.stream()
                .filter(fb -> fb.getTechnicalScore() != null)
                .mapToDouble(InterviewFeedback::getTechnicalScore)
                .average()
                .orElse(0.0));

        double avgCommunication = round2(feedbacks.stream()
                .filter(fb -> fb.getCommunicationScore() != null)
                .mapToDouble(InterviewFeedback::getCommunicationScore)
                .average()
                .orElse(0.0));

        Recommendation latestRecommendation = feedbacks.stream()
                .max(Comparator
                        .comparing((InterviewFeedback fb) -> {
                            LocalDateTime scheduled = fb.getInterview() != null ? fb.getInterview().getScheduledAt() : null;
                            return scheduled != null ? scheduled : fb.getCreatedAt();
                        }, Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(InterviewFeedback::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(InterviewFeedback::getRecommendation)
                .orElse(null);

        CandidateProfile profile = application.getCandidateProfile();
        User candidate = profile != null ? profile.getUser() : null;

        return CandidateRankingDto.builder()
                .applicationId(application.getId())
                .candidateId(profile != null ? profile.getId() : null)
                .candidateName(fullName(candidate))
                .candidateEmail(candidate != null ? candidate.getEmail() : null)
                .jobId(job.getId())
                .jobTitle(job.getTitle())
                .applicationStatus(application.getStatus())
                .averageScore(avgOverall)
                .averageTechnicalScore(avgTechnical)
                .averageCommunicationScore(avgCommunication)
                .evaluationCount(feedbacks.size())
                .recommendation(latestRecommendation)
                .build();
    }

    private CandidateRankingDto buildUnscoredRow(Application application, Job job) {
        CandidateProfile profile = application.getCandidateProfile();
        User candidate = profile != null ? profile.getUser() : null;

        return CandidateRankingDto.builder()
                .rank(null)
                .applicationId(application.getId())
                .candidateId(profile != null ? profile.getId() : null)
                .candidateName(fullName(candidate))
                .candidateEmail(candidate != null ? candidate.getEmail() : null)
                .jobId(job.getId())
                .jobTitle(job.getTitle())
                .applicationStatus(application.getStatus())
                .averageScore(null)
                .averageTechnicalScore(null)
                .averageCommunicationScore(null)
                .evaluationCount(0)
                .recommendation(null)
                .build();
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static String fullName(User user) {
        if (user == null) {
            return "Unknown";
        }
        if (user.getFirstName() != null) {
            return user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "");
        }
        return user.getUsername();
    }
}
