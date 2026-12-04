package com.rms.controller;

import com.rms.dto.*;
import com.rms.service.RecruiterTeamService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

/**
 * Endpoints for recruiter team creation, member invitations, approval submission,
 * and administrator approval/rejection.
 */
@RestController
@RequiredArgsConstructor
public class RecruiterTeamController {

    private final RecruiterTeamService teamService;

    @PostMapping("/api/teams")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<RecruiterTeamResponseDto> createTeam(@Valid @RequestBody RecruiterTeamRequestDto request) {
        RecruiterTeamResponseDto created = teamService.createTeam(request);
        return ResponseEntity.created(URI.create("/api/teams/" + created.getId())).body(created);
    }

    @GetMapping("/api/teams/my")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<RecruiterTeamResponseDto>> getMyTeams() {
        return ResponseEntity.ok(teamService.getMyTeams());
    }

    @GetMapping("/api/teams/my/approved")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<RecruiterTeamResponseDto>> getMyApprovedTeams() {
        return ResponseEntity.ok(teamService.getMyApprovedTeams());
    }

    @GetMapping("/api/teams/{id}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<RecruiterTeamResponseDto> getTeamById(@PathVariable Long id) {
        return ResponseEntity.ok(teamService.getTeamById(id));
    }

    @GetMapping("/api/teams/{id}/invitable-recruiters")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<UserResponseDto>> getInvitableRecruiters(@PathVariable Long id) {
        return ResponseEntity.ok(teamService.getInvitableRecruiters(id));
    }

    @PostMapping("/api/teams/{id}/invite")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<TeamInvitationResponseDto> inviteRecruiter(
            @PathVariable Long id,
            @RequestBody TeamInviteRequestDto request) {
        return ResponseEntity.ok(teamService.inviteRecruiter(id, request));
    }

    @GetMapping("/api/teams/invitations/pending")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<List<TeamInvitationResponseDto>> getMyPendingInvitations() {
        return ResponseEntity.ok(teamService.getMyPendingInvitations());
    }

    @PutMapping("/api/teams/invitations/{invitationId}/accept")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<TeamInvitationResponseDto> acceptInvitation(@PathVariable Long invitationId) {
        return ResponseEntity.ok(teamService.acceptInvitation(invitationId));
    }

    @PutMapping("/api/teams/invitations/{invitationId}/reject")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<TeamInvitationResponseDto> rejectInvitation(@PathVariable Long invitationId) {
        return ResponseEntity.ok(teamService.rejectInvitation(invitationId));
    }

    @PutMapping("/api/teams/{id}/submit")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<RecruiterTeamResponseDto> submitForApproval(@PathVariable Long id) {
        return ResponseEntity.ok(teamService.submitTeamForApproval(id));
    }

    @DeleteMapping("/api/teams/{id}/members/{recruiterId}")
    @PreAuthorize("hasAnyRole('RECRUITER', 'ADMIN')")
    public ResponseEntity<RecruiterTeamResponseDto> removeMember(
            @PathVariable Long id,
            @PathVariable Long recruiterId) {
        return ResponseEntity.ok(teamService.removeMember(id, recruiterId));
    }

    // ---- Admin team approval endpoints ----

    @GetMapping("/api/admin/teams")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<RecruiterTeamResponseDto>> getAllTeamsForAdmin() {
        return ResponseEntity.ok(teamService.getAllTeamsForAdmin());
    }

    @GetMapping("/api/admin/teams/pending")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<RecruiterTeamResponseDto>> getPendingTeamsForAdmin() {
        return ResponseEntity.ok(teamService.getPendingApprovalTeamsForAdmin());
    }

    @PutMapping("/api/admin/teams/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RecruiterTeamResponseDto> approveTeam(@PathVariable Long id) {
        return ResponseEntity.ok(teamService.approveTeam(id));
    }

    @PutMapping("/api/admin/teams/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RecruiterTeamResponseDto> rejectTeam(@PathVariable Long id) {
        return ResponseEntity.ok(teamService.rejectTeam(id));
    }
}
