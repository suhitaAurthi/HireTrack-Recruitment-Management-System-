package com.rms.service;

import com.rms.dto.CandidateRankingDto;
import com.rms.dto.JobRankingResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.JobRepository;
import com.rms.service.impl.RankingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RankingServiceImplTest {

    @Mock private JobRepository jobRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private InterviewFeedbackRepository interviewFeedbackRepository;

    @InjectMocks private RankingServiceImpl rankingService;

    private Job job;
    private Application appA;
    private Application appB;
    private Application appC;
    private Application appUnscored;

    @BeforeEach
    void setUp() {
        job = Job.builder().id(10L).title("Backend Engineer").department("Engineering").active(true).build();

        appA = makeApplication(1L, "Candidate", "A", "a@test.com", ApplicationStatus.INTERVIEW_SCHEDULED);
        appB = makeApplication(2L, "Candidate", "B", "b@test.com", ApplicationStatus.INTERVIEW_SCHEDULED);
        appC = makeApplication(3L, "Candidate", "C", "c@test.com", ApplicationStatus.INTERVIEW_SCHEDULED);
        appUnscored = makeApplication(4L, "Candidate", "D", "d@test.com", ApplicationStatus.SHORTLISTED);
    }

    private Application makeApplication(Long id, String first, String last, String email, ApplicationStatus status) {
        User u = User.builder().id(id).username(first.toLowerCase() + id).firstName(first).lastName(last).email(email).build();
        CandidateProfile cp = CandidateProfile.builder().id(id * 10).user(u).build();
        return Application.builder().id(id).candidateProfile(cp).job(job).status(status).build();
    }

    private InterviewFeedback makeFeedback(Long id, Application app, InterviewStatus status,
                                           double tech, double comm, double overall,
                                           Recommendation rec, LocalDateTime scheduledAt) {
        Interview interview = Interview.builder()
                .id(id * 100)
                .application(app)
                .status(status)
                .scheduledAt(scheduledAt)
                .build();
        return InterviewFeedback.builder()
                .id(id)
                .interview(interview)
                .technicalScore(tech)
                .communicationScore(comm)
                .overallScore(overall)
                .recommendation(rec)
                .build();
    }

    @Test
    void getJobRanking_ranksDescendingByAverageCompletedScoreAndSeparatesUnscored() {
        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));
        when(applicationRepository.findByJobIdWithCandidate(10L))
                .thenReturn(List.of(appC, appA, appUnscored, appB));

        LocalDateTime t1 = LocalDateTime.now().minusDays(2);
        LocalDateTime t2 = LocalDateTime.now().minusDays(1);

        // Candidate A: two completed rounds -> avg (90 + 94) / 2 = 92.0, latest rec = HIRE
        InterviewFeedback fbA1 = makeFeedback(1L, appA, InterviewStatus.COMPLETED, 88, 92, 90.0, Recommendation.HOLD, t1);
        InterviewFeedback fbA2 = makeFeedback(2L, appA, InterviewStatus.COMPLETED, 96, 92, 94.0, Recommendation.HIRE, t2);
        // Candidate B: one completed round -> 85.0
        InterviewFeedback fbB1 = makeFeedback(3L, appB, InterviewStatus.COMPLETED, 80, 90, 85.0, Recommendation.HIRE, t1);
        // Candidate C: one completed round -> 78.0
        InterviewFeedback fbC1 = makeFeedback(4L, appC, InterviewStatus.COMPLETED, 76, 80, 78.0, Recommendation.HOLD, t1);

        when(interviewFeedbackRepository.findByInterviewApplicationJobIdAndInterviewStatus(10L, InterviewStatus.COMPLETED))
                .thenReturn(List.of(fbC1, fbA1, fbB1, fbA2));

        JobRankingResponseDto result = rankingService.getJobRanking(10L);

        assertThat(result.getJobTitle()).isEqualTo("Backend Engineer");
        assertThat(result.getTotalApplicants()).isEqualTo(4);
        assertThat(result.getRankedCount()).isEqualTo(3);
        assertThat(result.getUnscoredCount()).isEqualTo(1);
        assertThat(result.getHighestScore()).isEqualTo(92.0);
        assertThat(result.getAverageJobScore()).isEqualTo(85.0);

        // Ranked candidates descending: A (92, #1), B (85, #2), C (78, #3)
        List<CandidateRankingDto> ranked = result.getRankedCandidates();
        assertThat(ranked).hasSize(3);
        assertThat(ranked.get(0).getCandidateName()).isEqualTo("Candidate A");
        assertThat(ranked.get(0).getAverageScore()).isEqualTo(92.0);
        assertThat(ranked.get(0).getRank()).isEqualTo(1);
        assertThat(ranked.get(0).getEvaluationCount()).isEqualTo(2);
        assertThat(ranked.get(0).getRecommendation()).isEqualTo(Recommendation.HIRE);

        assertThat(ranked.get(1).getCandidateName()).isEqualTo("Candidate B");
        assertThat(ranked.get(1).getAverageScore()).isEqualTo(85.0);
        assertThat(ranked.get(1).getRank()).isEqualTo(2);

        assertThat(ranked.get(2).getCandidateName()).isEqualTo("Candidate C");
        assertThat(ranked.get(2).getAverageScore()).isEqualTo(78.0);
        assertThat(ranked.get(2).getRank()).isEqualTo(3);

        // Unscored applicant is separated and NOT given score 0
        List<CandidateRankingDto> unscored = result.getUnscoredCandidates();
        assertThat(unscored).hasSize(1);
        assertThat(unscored.get(0).getCandidateName()).isEqualTo("Candidate D");
        assertThat(unscored.get(0).getAverageScore()).isNull();
        assertThat(unscored.get(0).getRank()).isNull();
        assertThat(unscored.get(0).getRecommendation()).isNull();
        assertThat(unscored.get(0).getEvaluationCount()).isZero();
    }

    @Test
    void getJobRanking_handlesTiedScoresWithCompetitionRanking() {
        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));
        when(applicationRepository.findByJobIdWithCandidate(10L)).thenReturn(List.of(appA, appB, appC));

        LocalDateTime now = LocalDateTime.now().minusDays(1);
        InterviewFeedback fbA = makeFeedback(1L, appA, InterviewStatus.COMPLETED, 90, 80, 85.0, Recommendation.HIRE, now);
        InterviewFeedback fbB = makeFeedback(2L, appB, InterviewStatus.COMPLETED, 80, 90, 85.0, Recommendation.HIRE, now);
        InterviewFeedback fbC = makeFeedback(3L, appC, InterviewStatus.COMPLETED, 70, 70, 70.0, Recommendation.HOLD, now);

        when(interviewFeedbackRepository.findByInterviewApplicationJobIdAndInterviewStatus(10L, InterviewStatus.COMPLETED))
                .thenReturn(List.of(fbA, fbB, fbC));

        List<CandidateRankingDto> ranked = rankingService.getRankedCandidatesForJob(10L);

        // Both A and B have 85.0 -> both get Rank #1 (A first via higher technical score); C gets Rank #3
        assertThat(ranked.get(0).getRank()).isEqualTo(1);
        assertThat(ranked.get(0).getCandidateName()).isEqualTo("Candidate A");
        assertThat(ranked.get(1).getRank()).isEqualTo(1);
        assertThat(ranked.get(1).getCandidateName()).isEqualTo("Candidate B");
        assertThat(ranked.get(2).getRank()).isEqualTo(3);
        assertThat(ranked.get(2).getCandidateName()).isEqualTo("Candidate C");
    }

    @Test
    void getJobRanking_ignoresNonCompletedInterviewFeedbackDefensively() {
        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));
        when(applicationRepository.findByJobIdWithCandidate(10L)).thenReturn(List.of(appA));

        InterviewFeedback cancelledFb = makeFeedback(1L, appA, InterviewStatus.CANCELLED, 90, 90, 90.0, Recommendation.HIRE, LocalDateTime.now());
        when(interviewFeedbackRepository.findByInterviewApplicationJobIdAndInterviewStatus(10L, InterviewStatus.COMPLETED))
                .thenReturn(List.of(cancelledFb));

        JobRankingResponseDto result = rankingService.getJobRanking(10L);

        assertThat(result.getRankedCandidates()).isEmpty();
        assertThat(result.getUnscoredCandidates()).hasSize(1);
        assertThat(result.getHighestScore()).isNull();
    }

    @Test
    void getJobRanking_throwsWhenJobMissingOrNull() {
        assertThatThrownBy(() -> rankingService.getJobRanking(null))
                .isInstanceOf(InvalidRequestException.class);

        when(jobRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> rankingService.getJobRanking(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
