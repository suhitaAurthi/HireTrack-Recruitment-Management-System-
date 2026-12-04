package com.rms;

import com.rms.dto.CandidateRankingDto;
import com.rms.dto.JobRankingResponseDto;
import com.rms.entity.*;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.JobRepository;
import com.rms.service.impl.RankingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RankingServiceTest {

    @Mock private JobRepository jobRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private InterviewFeedbackRepository interviewFeedbackRepository;

    @InjectMocks private RankingServiceImpl rankingService;

    private Job job;
    private Application appA;
    private Application appB;
    private Application appC;
    private Application appNoFeedback;

    @BeforeEach
    void setUp() {
        job = Job.builder().id(10L).title("Senior Java Engineer").department("Engineering").active(true).build();
        appA = buildApplication(1L, "Candidate", "A", ApplicationStatus.INTERVIEW_SCHEDULED);
        appB = buildApplication(2L, "Candidate", "B", ApplicationStatus.INTERVIEW_SCHEDULED);
        appC = buildApplication(3L, "Candidate", "C", ApplicationStatus.INTERVIEW_SCHEDULED);
        appNoFeedback = buildApplication(4L, "Candidate", "Unscored", ApplicationStatus.SHORTLISTED);
    }

    private Application buildApplication(Long id, String first, String last, ApplicationStatus status) {
        User u = User.builder().id(id).username(first.toLowerCase() + id)
                .firstName(first).lastName(last).email(first.toLowerCase() + id + "@test.com").build();
        CandidateProfile cp = CandidateProfile.builder().id(id * 10).user(u).build();
        return Application.builder().id(id).candidateProfile(cp).job(job).status(status).build();
    }

    private InterviewFeedback completedFeedback(Long id, Application app, double overall, Recommendation rec) {
        Interview interview = Interview.builder()
                .id(id * 100).application(app).status(InterviewStatus.COMPLETED)
                .scheduledAt(LocalDateTime.now().minusDays(1)).build();
        return InterviewFeedback.builder()
                .id(id).interview(interview)
                .technicalScore(overall).communicationScore(overall).overallScore(overall)
                .recommendation(rec).build();
    }

    @Test
    @DisplayName("Should rank scored candidates in descending order by average completed score")
    void rankCandidates_sortsDescendingWithCorrectPositions() {
        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));
        when(applicationRepository.findByJobIdWithCandidate(10L)).thenReturn(List.of(appC, appA, appB));
        when(interviewFeedbackRepository.findByInterviewApplicationJobIdAndInterviewStatus(10L, InterviewStatus.COMPLETED))
                .thenReturn(List.of(
                        completedFeedback(1L, appC, 78.0, Recommendation.HOLD),
                        completedFeedback(2L, appA, 92.0, Recommendation.HIRE),
                        completedFeedback(3L, appB, 85.0, Recommendation.HIRE)
                ));

        List<CandidateRankingDto> ranked = rankingService.getRankedCandidatesForJob(10L);

        assertThat(ranked).hasSize(3);
        assertThat(ranked).extracting(CandidateRankingDto::getCandidateName)
                .containsExactly("Candidate A", "Candidate B", "Candidate C");
        assertThat(ranked).extracting(CandidateRankingDto::getAverageScore)
                .containsExactly(92.0, 85.0, 78.0);
        assertThat(ranked).extracting(CandidateRankingDto::getRank)
                .containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("Should separate applicants with missing scores instead of treating them as zero")
    void rankCandidates_handlesMissingScoresSeparately() {
        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));
        when(applicationRepository.findByJobIdWithCandidate(10L)).thenReturn(List.of(appA, appNoFeedback));
        when(interviewFeedbackRepository.findByInterviewApplicationJobIdAndInterviewStatus(10L, InterviewStatus.COMPLETED))
                .thenReturn(List.of(completedFeedback(1L, appA, 90.0, Recommendation.HIRE)));

        JobRankingResponseDto report = rankingService.getJobRanking(10L);

        assertThat(report.getRankedCount()).isEqualTo(1);
        assertThat(report.getUnscoredCount()).isEqualTo(1);
        assertThat(report.getRankedCandidates().get(0).getCandidateName()).isEqualTo("Candidate A");
        assertThat(report.getUnscoredCandidates().get(0).getCandidateName()).isEqualTo("Candidate Unscored");
        assertThat(report.getUnscoredCandidates().get(0).getAverageScore()).isNull();
        assertThat(report.getUnscoredCandidates().get(0).getRank()).isNull();
    }
}
