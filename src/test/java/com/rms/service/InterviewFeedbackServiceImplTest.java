package com.rms.service;

import com.rms.dto.InterviewFeedbackRequestDto;
import com.rms.dto.InterviewFeedbackResponseDto;
import com.rms.entity.*;
import com.rms.exception.DuplicateResourceException;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.InterviewRepository;
import com.rms.service.impl.InterviewFeedbackServiceImpl;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InterviewFeedbackServiceImplTest {

    @Mock private InterviewFeedbackRepository interviewFeedbackRepository;
    @Mock private InterviewRepository interviewRepository;
    @Mock private ApplicationRepository applicationRepository;

    @InjectMocks private InterviewFeedbackServiceImpl feedbackService;

    private Interview interview;
    private InterviewFeedback existingFeedback;

    @BeforeEach
    void setUp() {
        User candidateUser = User.builder().id(1L).username("cand").email("cand@test.com").firstName("Ana").lastName("Roy").build();
        CandidateProfile profile = CandidateProfile.builder().id(10L).user(candidateUser).build();
        Job job = Job.builder().id(20L).title("Java Developer").build();
        Application application = Application.builder().id(30L).candidateProfile(profile).job(job).build();
        User interviewer = User.builder().id(2L).username("rec").firstName("Rita").lastName("Khan").build();

        interview = Interview.builder()
                .id(100L)
                .application(application)
                .interviewer(interviewer)
                .scheduledAt(LocalDateTime.now().plusDays(1))
                .mode(InterviewMode.ONLINE)
                .status(InterviewStatus.SCHEDULED)
                .build();

        existingFeedback = InterviewFeedback.builder()
                .id(50L)
                .interview(interview)
                .technicalScore(80.0)
                .communicationScore(90.0)
                .overallScore(85.0)
                .comments("Strong problem solving.")
                .recommendation(Recommendation.HIRE)
                .build();
    }

    private InterviewFeedbackRequestDto validRequest() {
        return InterviewFeedbackRequestDto.builder()
                .interviewId(100L)
                .technicalScore(85.0)
                .communicationScore(90.0)
                .comments("Great technical depth and clear communication.")
                .recommendation(Recommendation.HIRE)
                .build();
    }

    @Test
    void calculateOverallScore_returnsEqualWeightedAverage() {
        assertThat(feedbackService.calculateOverallScore(85.0, 90.0)).isEqualTo(87.5);
        assertThat(feedbackService.calculateOverallScore(0.0, 100.0)).isEqualTo(50.0);
        assertThat(feedbackService.calculateOverallScore(0.0, 0.0)).isEqualTo(0.0);
        assertThat(feedbackService.calculateOverallScore(100.0, 100.0)).isEqualTo(100.0);
    }

    @Test
    void calculateOverallScore_rejectsScoresOutside0To100() {
        assertThatThrownBy(() -> feedbackService.calculateOverallScore(-0.1, 80.0))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 0 and 100");
        assertThatThrownBy(() -> feedbackService.calculateOverallScore(80.0, 100.5))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 0 and 100");
        assertThatThrownBy(() -> feedbackService.calculateOverallScore(null, 80.0))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> feedbackService.calculateOverallScore(Double.NaN, 80.0))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void submitFeedback_savesFeedbackCalculatesScoreAndCompletesInterview() {
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(interview));
        when(interviewFeedbackRepository.existsByInterviewId(100L)).thenReturn(false);
        when(interviewFeedbackRepository.save(any(InterviewFeedback.class))).thenAnswer(inv -> {
            InterviewFeedback fb = inv.getArgument(0);
            fb.setId(50L);
            return fb;
        });

        InterviewFeedbackResponseDto result = feedbackService.submitFeedback(validRequest());

        assertThat(result.getId()).isEqualTo(50L);
        assertThat(result.getInterviewId()).isEqualTo(100L);
        assertThat(result.getTechnicalScore()).isEqualTo(85.0);
        assertThat(result.getCommunicationScore()).isEqualTo(90.0);
        assertThat(result.getOverallScore()).isEqualTo(87.5);
        assertThat(result.getRecommendation()).isEqualTo(Recommendation.HIRE);
        assertThat(result.getCandidateFullName()).isEqualTo("Ana Roy");
        assertThat(result.getJobTitle()).isEqualTo("Java Developer");
        assertThat(interview.getStatus()).isEqualTo(InterviewStatus.COMPLETED);
        verify(interviewRepository).save(interview);
    }

    @Test
    void submitFeedback_rejectsDuplicateFeedbackForSameInterview() {
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(interview));
        when(interviewFeedbackRepository.existsByInterviewId(100L)).thenReturn(true);

        assertThatThrownBy(() -> feedbackService.submitFeedback(validRequest()))
                .isInstanceOf(DuplicateResourceException.class);
        verify(interviewFeedbackRepository, never()).save(any());
    }

    @Test
    void submitFeedback_rejectsCancelledInterview() {
        interview.setStatus(InterviewStatus.CANCELLED);
        when(interviewRepository.findById(100L)).thenReturn(Optional.of(interview));

        assertThatThrownBy(() -> feedbackService.submitFeedback(validRequest()))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("cancelled interview");
        verify(interviewFeedbackRepository, never()).save(any());
    }

    @Test
    void submitFeedback_rejectsMissingInterviewOrRecommendation() {
        InterviewFeedbackRequestDto noInterview = validRequest();
        noInterview.setInterviewId(null);
        assertThatThrownBy(() -> feedbackService.submitFeedback(noInterview))
                .isInstanceOf(InvalidRequestException.class);

        InterviewFeedbackRequestDto noRec = validRequest();
        noRec.setRecommendation(null);
        assertThatThrownBy(() -> feedbackService.submitFeedback(noRec))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void submitFeedback_throwsWhenInterviewNotFound() {
        when(interviewRepository.findById(100L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> feedbackService.submitFeedback(validRequest()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updateFeedback_recalculatesOverallScoreAndSavesChanges() {
        when(interviewFeedbackRepository.findById(50L)).thenReturn(Optional.of(existingFeedback));
        when(interviewFeedbackRepository.save(any(InterviewFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        InterviewFeedbackRequestDto updateReq = InterviewFeedbackRequestDto.builder()
                .technicalScore(70.0)
                .communicationScore(80.0)
                .comments("Needs more system design experience.")
                .recommendation(Recommendation.HOLD)
                .build();

        InterviewFeedbackResponseDto result = feedbackService.updateFeedback(50L, updateReq);

        assertThat(result.getTechnicalScore()).isEqualTo(70.0);
        assertThat(result.getCommunicationScore()).isEqualTo(80.0);
        assertThat(result.getOverallScore()).isEqualTo(75.0);
        assertThat(result.getRecommendation()).isEqualTo(Recommendation.HOLD);
        assertThat(result.getComments()).isEqualTo("Needs more system design experience.");
    }

    @Test
    void updateFeedback_rejectsReassigningToAnotherInterview() {
        when(interviewFeedbackRepository.findById(50L)).thenReturn(Optional.of(existingFeedback));
        InterviewFeedbackRequestDto updateReq = validRequest();
        updateReq.setInterviewId(999L);

        assertThatThrownBy(() -> feedbackService.updateFeedback(50L, updateReq))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("different interview");
    }

    @Test
    void saveRecommendation_updatesRecommendationOnly() {
        when(interviewFeedbackRepository.findById(50L)).thenReturn(Optional.of(existingFeedback));
        when(interviewFeedbackRepository.save(any(InterviewFeedback.class))).thenAnswer(inv -> inv.getArgument(0));

        InterviewFeedbackResponseDto result = feedbackService.saveRecommendation(50L, Recommendation.REJECT);

        assertThat(result.getRecommendation()).isEqualTo(Recommendation.REJECT);
        assertThat(result.getOverallScore()).isEqualTo(85.0);
    }

    @Test
    void saveRecommendation_rejectsNullRecommendation() {
        assertThatThrownBy(() -> feedbackService.saveRecommendation(50L, null))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void getFeedbackByInterviewId_returnsMappedFeedback() {
        when(interviewFeedbackRepository.findByInterviewId(100L)).thenReturn(Optional.of(existingFeedback));

        InterviewFeedbackResponseDto result = feedbackService.getFeedbackByInterviewId(100L);

        assertThat(result.getId()).isEqualTo(50L);
        assertThat(result.getOverallScore()).isEqualTo(85.0);
    }

    @Test
    void getFeedbackByInterviewId_throwsWhenNotFound() {
        when(interviewFeedbackRepository.findByInterviewId(100L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> feedbackService.getFeedbackByInterviewId(100L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getFeedbackByApplicationId_returnsListAndChecksExistence() {
        when(applicationRepository.existsById(30L)).thenReturn(true);
        when(interviewFeedbackRepository.findByInterviewApplicationId(30L)).thenReturn(List.of(existingFeedback));

        assertThat(feedbackService.getFeedbackByApplicationId(30L)).hasSize(1);

        when(applicationRepository.existsById(99L)).thenReturn(false);
        assertThatThrownBy(() -> feedbackService.getFeedbackByApplicationId(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
