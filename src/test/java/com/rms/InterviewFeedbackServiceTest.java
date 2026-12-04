package com.rms;

import com.rms.dto.InterviewFeedbackRequestDto;
import com.rms.dto.InterviewFeedbackResponseDto;
import com.rms.entity.*;
import com.rms.exception.InvalidRequestException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.InterviewRepository;
import com.rms.service.impl.InterviewFeedbackServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InterviewFeedbackServiceTest {

    @Mock private InterviewFeedbackRepository interviewFeedbackRepository;
    @Mock private InterviewRepository interviewRepository;
    @Mock private ApplicationRepository applicationRepository;

    @InjectMocks private InterviewFeedbackServiceImpl feedbackService;

    private Interview interview;

    @BeforeEach
    void setUp() {
        User candidate = User.builder().id(1L).username("alice").email("alice@test.com").firstName("Alice").build();
        CandidateProfile profile = CandidateProfile.builder().id(10L).user(candidate).build();
        Job job = Job.builder().id(20L).title("Java Developer").build();
        Application application = Application.builder().id(30L).candidateProfile(profile).job(job).build();
        User interviewer = User.builder().id(2L).username("rec").firstName("Rita").build();

        interview = Interview.builder()
                .id(100L)
                .application(application)
                .interviewer(interviewer)
                .scheduledAt(LocalDateTime.now().plusDays(1))
                .mode(InterviewMode.ONLINE)
                .status(InterviewStatus.SCHEDULED)
                .build();
    }

    @Test
    @DisplayName("Should save feedback, compute overall score, and mark interview COMPLETED")
    void saveFeedback_persistsEvaluationAndCompletesInterview() {
        InterviewFeedbackRequestDto request = InterviewFeedbackRequestDto.builder()
                .interviewId(100L)
                .technicalScore(88.0)
                .communicationScore(92.0)
                .comments("Strong Spring Boot architecture skills.")
                .recommendation(Recommendation.HIRE)
                .build();

        when(interviewRepository.findById(100L)).thenReturn(Optional.of(interview));
        when(interviewFeedbackRepository.existsByInterviewId(100L)).thenReturn(false);
        when(interviewFeedbackRepository.save(any(InterviewFeedback.class))).thenAnswer(inv -> {
            InterviewFeedback fb = inv.getArgument(0);
            fb.setId(77L);
            return fb;
        });

        InterviewFeedbackResponseDto result = feedbackService.submitFeedback(request);

        assertThat(result.getId()).isEqualTo(77L);
        assertThat(result.getTechnicalScore()).isEqualTo(88.0);
        assertThat(result.getCommunicationScore()).isEqualTo(92.0);
        assertThat(result.getOverallScore()).isEqualTo(90.0);
        assertThat(result.getRecommendation()).isEqualTo(Recommendation.HIRE);
        assertThat(interview.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
        verify(interviewRepository).save(interview);
    }

    @Test
    @DisplayName("Should calculate overall score as the equal-weighted mean (technical + communication) / 2")
    void calculateOverallScore_returnsExpectedAverage() {
        assertThat(feedbackService.calculateOverallScore(85.0, 90.0)).isEqualTo(87.5);
        assertThat(feedbackService.calculateOverallScore(100.0, 60.0)).isEqualTo(80.0);
        assertThat(feedbackService.calculateOverallScore(0.0, 0.0)).isEqualTo(0.0);
    }

    @Test
    @DisplayName("Should reject scores outside the 0-100 range or null")
    void rejectInvalidScores_throwsInvalidRequestException() {
        InterviewFeedbackRequestDto tooHigh = InterviewFeedbackRequestDto.builder()
                .interviewId(100L).technicalScore(101.0).communicationScore(80.0)
                .recommendation(Recommendation.HIRE).build();

        InterviewFeedbackRequestDto negative = InterviewFeedbackRequestDto.builder()
                .interviewId(100L).technicalScore(75.0).communicationScore(-1.0)
                .recommendation(Recommendation.HOLD).build();

        InterviewFeedbackRequestDto missing = InterviewFeedbackRequestDto.builder()
                .interviewId(100L).technicalScore(null).communicationScore(80.0)
                .recommendation(Recommendation.HOLD).build();

        assertThatThrownBy(() -> feedbackService.submitFeedback(tooHigh))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 0 and 100");
        assertThatThrownBy(() -> feedbackService.submitFeedback(negative))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 0 and 100");
        assertThatThrownBy(() -> feedbackService.submitFeedback(missing))
                .isInstanceOf(InvalidRequestException.class);

        verify(interviewFeedbackRepository, never()).save(any());
    }
}
