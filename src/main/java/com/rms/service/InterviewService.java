package com.rms.service;

import com.rms.dto.InterviewRequestDto;
import com.rms.dto.InterviewResponseDto;

import java.util.List;

public interface InterviewService {

    InterviewResponseDto scheduleInterview(InterviewRequestDto request);

    InterviewResponseDto updateInterview(Long interviewId, InterviewRequestDto request);

    InterviewResponseDto cancelInterview(Long interviewId);

    InterviewResponseDto getInterviewById(Long interviewId);

    List<InterviewResponseDto> getAllInterviews();

    List<InterviewResponseDto> getInterviewsByApplication(Long applicationId);

    List<InterviewResponseDto> getUpcomingInterviews();
}
