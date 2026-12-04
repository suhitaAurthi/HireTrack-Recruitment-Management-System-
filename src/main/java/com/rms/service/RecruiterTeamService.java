package com.rms.service;

import com.rms.dto.RecruiterTeamRequestDto;
import com.rms.dto.RecruiterTeamResponseDto;
import com.rms.dto.TeamInvitationResponseDto;
import com.rms.dto.TeamInviteRequestDto;
import com.rms.dto.UserResponseDto;

import java.util.List;
import java.util.Set;

public interface RecruiterTeamService {

    RecruiterTeamResponseDto createTeam(RecruiterTeamRequestDto request);

    TeamInvitationResponseDto inviteRecruiter(Long teamId, TeamInviteRequestDto request);

    TeamInvitationResponseDto acceptInvitation(Long invitationId);

    TeamInvitationResponseDto rejectInvitation(Long invitationId);

    RecruiterTeamResponseDto submitTeamForApproval(Long teamId);

    RecruiterTeamResponseDto approveTeam(Long teamId);

    RecruiterTeamResponseDto rejectTeam(Long teamId);

    List<RecruiterTeamResponseDto> getMyTeams();

    List<RecruiterTeamResponseDto> getMyApprovedTeams();

    RecruiterTeamResponseDto getTeamById(Long teamId);

    List<TeamInvitationResponseDto> getMyPendingInvitations();

    List<RecruiterTeamResponseDto> getAllTeamsForAdmin();

    List<RecruiterTeamResponseDto> getPendingApprovalTeamsForAdmin();

    RecruiterTeamResponseDto removeMember(Long teamId, Long recruiterId);

    List<UserResponseDto> getInvitableRecruiters(Long teamId);

    // ---- Authorization query helpers used across Job and Interview modules ----

    Set<Long> getApprovedTeamIds(Long recruiterId);

    Set<Long> getApprovedTeammateIds(Long recruiterId);

    boolean isApprovedMember(Long teamId, Long recruiterId);
}
