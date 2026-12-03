package com.rms.service.impl;

import com.rms.dto.InterviewFeedbackRequestDto;
import com.rms.dto.InterviewFeedbackResponseDto;
import com.rms.entity.*;
import com.rms.exception.DuplicateResourceException;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.ApplicationRepository;
import com.rms.repository.InterviewFeedbackRepository;
import com.rms.repository.InterviewRepository;
import com.rms.service.InterviewFeedbackService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class InterviewFeedbackServiceImpl implements InterviewFeedbackService {

    public static final double MIN_SCORE = 0.0;
    public static final double MAX_SCORE = 100.0;

    private final InterviewFeedbackRepository interviewFeedbackRepository;
    private final InterviewRepository interviewRepository;
    private final ApplicationRepository applicationRepository;

    @Override
    public InterviewFeedbackResponseDto submitFeedback(InterviewFeedbackRequestDto request) {
        if (request == null) {
            throw new InvalidRequestException("Feedback details are required");
        }
        if (request.getInterviewId() == null) {
            throw new InvalidRequestException("Interview ID is required to submit feedback");
        }

        validateScoresAndRecommendation(
                request.getTechnicalScore(),
                request.getCommunicationScore(),
                request.getRecommendation()
        );

        Interview interview = interviewRepository.findById(request.getInterviewId())
                .orElseThrow(() -> new ResourceNotFoundException("Interview not found with ID: " + request.getInterviewId()));

        if (interview.getStatus() == InterviewStatus.CANCELLED) {
            throw new InvalidRequestException("Cannot submit feedback for a cancelled interview");
        }

        if (interviewFeedbackRepository.existsByInterviewId(interview.getId())) {
            throw new DuplicateResourceException("Feedback has already been submitted for interview ID: " + interview.getId());
        }

        double overallScore = calculateOverallScore(request.getTechnicalScore(), request.getCommunicationScore());

        InterviewFeedback feedback = InterviewFeedback.builder()
                .interview(interview)
                .technicalScore(request.getTechnicalScore())
                .communicationScore(request.getCommunicationScore())
                .overallScore(overallScore)
                .comments(trimToNull(request.getComments()))
                .recommendation(request.getRecommendation())
                .build();

        InterviewFeedback saved = interviewFeedbackRepository.save(feedback);

        // Once evaluation feedback is submitted, mark a scheduled interview as completed.
        if (interview.getStatus() == InterviewStatus.SCHEDULED) {
            interview.setStatus(InterviewStatus.COMPLETED);
            interviewRepository.save(interview);
        }

        return mapToDto(saved);
    }

    @Override
    public InterviewFeedbackResponseDto updateFeedback(Long feedbackId, InterviewFeedbackRequestDto request) {
        if (request == null) {
            throw new InvalidRequestException("Feedback details are required");
        }

        InterviewFeedback feedback = findFeedback(feedbackId);

        if (request.getInterviewId() != null
                && !request.getInterviewId().equals(feedback.getInterview().getId())) {
            throw new InvalidRequestException("Feedback cannot be reassigned to a different interview");
        }

        validateScoresAndRecommendation(
                request.getTechnicalScore(),
                request.getCommunicationScore(),
                request.getRecommendation()
        );

        double overallScore = calculateOverallScore(request.getTechnicalScore(), request.getCommunicationScore());

        feedback.setTechnicalScore(request.getTechnicalScore());
        feedback.setCommunicationScore(request.getCommunicationScore());
        feedback.setOverallScore(overallScore);
        feedback.setComments(trimToNull(request.getComments()));
        feedback.setRecommendation(request.getRecommendation());

        return mapToDto(interviewFeedbackRepository.save(feedback));
    }

    @Override
    @Transactional(readOnly = true)
    public InterviewFeedbackResponseDto getFeedbackById(Long feedbackId) {
        return mapToDto(findFeedback(feedbackId));
    }

    @Override
    @Transactional(readOnly = true)
    public InterviewFeedbackResponseDto getFeedbackByInterviewId(Long interviewId) {
        if (interviewId == null) {
            throw new InvalidRequestException("Interview ID is required");
        }
        InterviewFeedback feedback = interviewFeedbackRepository.findByInterviewId(interviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Feedback not found for interview ID: " + interviewId));
        return mapToDto(feedback);
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewFeedbackResponseDto> getFeedbackByApplicationId(Long applicationId) {
        if (applicationId == null || !applicationRepository.existsById(applicationId)) {
            throw new ResourceNotFoundException("Application not found with ID: " + applicationId);
        }
        return interviewFeedbackRepository.findByInterviewApplicationId(applicationId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InterviewFeedbackResponseDto> getAllFeedback() {
        return interviewFeedbackRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    public InterviewFeedbackResponseDto saveRecommendation(Long feedbackId, Recommendation recommendation) {
        if (recommendation == null) {
            throw new InvalidRequestException("Recommendation (HIRE, HOLD, or REJECT) is required");
        }

        InterviewFeedback feedback = findFeedback(feedbackId);
        feedback.setRecommendation(recommendation);

        return mapToDto(interviewFeedbackRepository.save(feedback));
    }

    @Override
    public double calculateOverallScore(Double technicalScore, Double communicationScore) {
        validateScore("Technical score", technicalScore);
        validateScore("Communication score", communicationScore);

        double average = (technicalScore + communicationScore) / 2.0;
        return Math.round(average * 100.0) / 100.0;
    }

    // ------------------------------------------------------------- validation

    private void validateScoresAndRecommendation(Double technicalScore, Double communicationScore, Recommendation recommendation) {
        validateScore("Technical score", technicalScore);
        validateScore("Communication score", communicationScore);
        if (recommendation == null) {
            throw new InvalidRequestException("Recommendation (HIRE, HOLD, or REJECT) is required");
        }
    }

    private void validateScore(String fieldName, Double score) {
        if (score == null || score.isNaN() || score.isInfinite()) {
            throw new InvalidRequestException(fieldName + " is required and must be a valid number");
        }
        if (score < MIN_SCORE || score > MAX_SCORE) {
            throw new InvalidRequestException(fieldName + " must be between 0 and 100");
        }
    }

    private InterviewFeedback findFeedback(Long feedbackId) {
        return interviewFeedbackRepository.findById(feedbackId)
                .orElseThrow(() -> new ResourceNotFoundException("Interview feedback not found with ID: " + feedbackId));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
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

    private InterviewFeedbackResponseDto mapToDto(InterviewFeedback feedback) {
        Interview interview = feedback.getInterview();
        Application application = interview != null ? interview.getApplication() : null;
        Job job = application != null ? application.getJob() : null;
        CandidateProfile profile = application != null ? application.getCandidateProfile() : null;
        User candidate = profile != null ? profile.getUser() : null;
        User interviewer = interview != null ? interview.getInterviewer() : null;

        return InterviewFeedbackResponseDto.builder()
                .id(feedback.getId())
                .interviewId(interview != null ? interview.getId() : null)
                .applicationId(application != null ? application.getId() : null)
                .jobId(job != null ? job.getId() : null)
                .jobTitle(job != null ? job.getTitle() : null)
                .candidateId(profile != null ? profile.getId() : null)
                .candidateFullName(fullName(candidate))
                .candidateEmail(candidate != null ? candidate.getEmail() : null)
                .interviewerId(interviewer != null ? interviewer.getId() : null)
                .interviewerFullName(fullName(interviewer))
                .technicalScore(feedback.getTechnicalScore())
                .communicationScore(feedback.getCommunicationScore())
                .overallScore(feedback.getOverallScore())
                .comments(feedback.getComments())
                .recommendation(feedback.getRecommendation())
                .createdAt(feedback.getCreatedAt())
                .updatedAt(feedback.getUpdatedAt())
                .build();
    }
}
