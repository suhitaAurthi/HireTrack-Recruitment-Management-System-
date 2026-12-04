package com.rms.service.impl;

import com.rms.dto.*;
import com.rms.entity.*;
import com.rms.exception.DuplicateResourceException;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.RecruiterTeamMemberRepository;
import com.rms.repository.RecruiterTeamRepository;
import com.rms.repository.TeamInvitationRepository;
import com.rms.repository.UserRepository;
import com.rms.service.NotificationService;
import com.rms.service.RecruiterTeamService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class RecruiterTeamServiceImpl implements RecruiterTeamService {

    private static final Logger log = LoggerFactory.getLogger(RecruiterTeamServiceImpl.class);

    private final RecruiterTeamRepository teamRepository;
    private final RecruiterTeamMemberRepository memberRepository;
    private final TeamInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Override
    public RecruiterTeamResponseDto createTeam(RecruiterTeamRequestDto request) {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new InvalidRequestException("Team name is required");
        }
        String trimmedName = request.getName().trim();
        if (teamRepository.existsByNameIgnoreCase(trimmedName)) {
            throw new DuplicateResourceException("A recruiter team named \"" + trimmedName + "\" already exists");
        }

        User creator = getCurrentUser();
        ensureRecruiterOrAdmin(creator);

        RecruiterTeam team = RecruiterTeam.builder()
                .name(trimmedName)
                .description(trimToNull(request.getDescription()))
                .createdBy(creator)
                .status(TeamStatus.PENDING)
                .submittedForApproval(false)
                .build();

        RecruiterTeam saved = teamRepository.save(team);

        memberRepository.save(RecruiterTeamMember.builder()
                .team(saved)
                .recruiter(creator)
                .build());

        return mapToDto(saved);
    }

    @Override
    public TeamInvitationResponseDto inviteRecruiter(Long teamId, TeamInviteRequestDto request) {
        if (request == null || (request.getRecruiterId() == null
                && (request.getRecruiterUsernameOrEmail() == null || request.getRecruiterUsernameOrEmail().isBlank()))) {
            throw new InvalidRequestException("Specify a recruiter ID, username, or email to invite");
        }

        User actor = getCurrentUser();
        RecruiterTeam team = findTeam(teamId);

        if (!isAdmin(actor) && !team.getCreatedBy().getId().equals(actor.getId())) {
            throw new AccessDeniedException("Only the team creator or an administrator can invite recruiters");
        }

        User target = resolveInvitedUser(request);
        if (!target.isEnabled()) {
            throw new InvalidRequestException("Cannot invite a disabled user account");
        }
        if (!hasRole(target, RoleType.ROLE_RECRUITER)) {
            throw new InvalidRequestException("Only registered recruiters can be invited to a recruiter team");
        }
        if (memberRepository.existsByTeamIdAndRecruiterId(teamId, target.getId())) {
            throw new DuplicateResourceException("This recruiter is already a member of team \"" + team.getName() + "\"");
        }
        if (invitationRepository.existsByTeamIdAndInvitedRecruiterIdAndStatus(teamId, target.getId(), InvitationStatus.PENDING)) {
            throw new DuplicateResourceException("A pending invitation already exists for this recruiter");
        }

        TeamInvitation saved = invitationRepository.save(TeamInvitation.builder()
                .team(team)
                .invitedRecruiter(target)
                .invitedBy(actor)
                .status(InvitationStatus.PENDING)
                .build());

        notifySafely(
                target.getId(),
                String.format("You have been invited by %s to join recruiter team \"%s\".",
                        fullName(actor), team.getName()),
                NotificationType.GENERAL
        );

        return mapInvitationToDto(saved);
    }

    @Override
    public TeamInvitationResponseDto acceptInvitation(Long invitationId) {
        User currentUser = getCurrentUser();
        TeamInvitation invitation = findInvitation(invitationId);

        if (!invitation.getInvitedRecruiter().getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("You can only respond to your own team invitations");
        }
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new InvalidRequestException("This invitation has already been " + invitation.getStatus());
        }

        invitation.setStatus(InvitationStatus.ACCEPTED);
        invitation.setRespondedAt(LocalDateTime.now());
        TeamInvitation saved = invitationRepository.save(invitation);

        Long teamId = invitation.getTeam().getId();
        if (!memberRepository.existsByTeamIdAndRecruiterId(teamId, currentUser.getId())) {
            memberRepository.save(RecruiterTeamMember.builder()
                    .team(invitation.getTeam())
                    .recruiter(currentUser)
                    .build());
        }

        notifySafely(
                invitation.getTeam().getCreatedBy().getId(),
                String.format("%s accepted your invitation to join team \"%s\".",
                        fullName(currentUser), invitation.getTeam().getName()),
                NotificationType.GENERAL
        );

        return mapInvitationToDto(saved);
    }

    @Override
    public TeamInvitationResponseDto rejectInvitation(Long invitationId) {
        User currentUser = getCurrentUser();
        TeamInvitation invitation = findInvitation(invitationId);

        if (!invitation.getInvitedRecruiter().getId().equals(currentUser.getId())) {
            throw new AccessDeniedException("You can only respond to your own team invitations");
        }
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new InvalidRequestException("This invitation has already been " + invitation.getStatus());
        }

        invitation.setStatus(InvitationStatus.REJECTED);
        invitation.setRespondedAt(LocalDateTime.now());
        TeamInvitation saved = invitationRepository.save(invitation);

        notifySafely(
                invitation.getTeam().getCreatedBy().getId(),
                String.format("%s declined your invitation to join team \"%s\".",
                        fullName(currentUser), invitation.getTeam().getName()),
                NotificationType.GENERAL
        );

        return mapInvitationToDto(saved);
    }

    @Override
    public RecruiterTeamResponseDto submitTeamForApproval(Long teamId) {
        User actor = getCurrentUser();
        RecruiterTeam team = findTeam(teamId);

        if (!isAdmin(actor) && !team.getCreatedBy().getId().equals(actor.getId())) {
            throw new AccessDeniedException("Only the team creator or an administrator can submit this team for approval");
        }
        if (team.getStatus() == TeamStatus.APPROVED) {
            throw new InvalidRequestException("This team is already approved");
        }

        team.setStatus(TeamStatus.PENDING);
        team.setSubmittedForApproval(true);
        team.setReviewedBy(null);
        team.setReviewedAt(null);

        return mapToDto(teamRepository.save(team));
    }

    @Override
    public RecruiterTeamResponseDto approveTeam(Long teamId) {
        User admin = getCurrentUser();
        if (!isAdmin(admin)) {
            throw new AccessDeniedException("Only administrators can approve recruiter teams");
        }

        RecruiterTeam team = findTeam(teamId);
        team.setStatus(TeamStatus.APPROVED);
        team.setSubmittedForApproval(true);
        team.setReviewedBy(admin);
        team.setReviewedAt(LocalDateTime.now());

        RecruiterTeam saved = teamRepository.save(team);

        notifySafely(
                team.getCreatedBy().getId(),
                String.format("Your recruiter team \"%s\" has been approved by an administrator and is now active.",
                        team.getName()),
                NotificationType.GENERAL
        );

        return mapToDto(saved);
    }

    @Override
    public RecruiterTeamResponseDto rejectTeam(Long teamId) {
        User admin = getCurrentUser();
        if (!isAdmin(admin)) {
            throw new AccessDeniedException("Only administrators can reject recruiter teams");
        }

        RecruiterTeam team = findTeam(teamId);
        team.setStatus(TeamStatus.REJECTED);
        team.setReviewedBy(admin);
        team.setReviewedAt(LocalDateTime.now());

        RecruiterTeam saved = teamRepository.save(team);

        notifySafely(
                team.getCreatedBy().getId(),
                String.format("Your recruiter team \"%s\" was rejected by an administrator.", team.getName()),
                NotificationType.GENERAL
        );

        return mapToDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecruiterTeamResponseDto> getMyTeams() {
        User currentUser = getCurrentUser();
        if (isAdmin(currentUser)) {
            return getAllTeamsForAdmin();
        }
        return memberRepository.findByRecruiterId(currentUser.getId())
                .stream()
                .map(RecruiterTeamMember::getTeam)
                .distinct()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecruiterTeamResponseDto> getMyApprovedTeams() {
        User currentUser = getCurrentUser();
        if (isAdmin(currentUser)) {
            return teamRepository.findByStatusOrderByCreatedAtDesc(TeamStatus.APPROVED)
                    .stream()
                    .map(this::mapToDto)
                    .toList();
        }
        return memberRepository.findByRecruiterIdAndTeamStatus(currentUser.getId(), TeamStatus.APPROVED)
                .stream()
                .map(RecruiterTeamMember::getTeam)
                .distinct()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RecruiterTeamResponseDto getTeamById(Long teamId) {
        User currentUser = getCurrentUser();
        RecruiterTeam team = findTeam(teamId);

        if (!isAdmin(currentUser) && !memberRepository.existsByTeamIdAndRecruiterId(teamId, currentUser.getId())) {
            throw new AccessDeniedException("You do not have access to this recruiter team");
        }
        return mapToDto(team);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TeamInvitationResponseDto> getMyPendingInvitations() {
        User currentUser = getCurrentUser();
        return invitationRepository
                .findByInvitedRecruiterIdAndStatusOrderByCreatedAtDesc(currentUser.getId(), InvitationStatus.PENDING)
                .stream()
                .map(this::mapInvitationToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecruiterTeamResponseDto> getAllTeamsForAdmin() {
        return teamRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecruiterTeamResponseDto> getPendingApprovalTeamsForAdmin() {
        return teamRepository.findBySubmittedForApprovalTrueAndStatusOrderByCreatedAtDesc(TeamStatus.PENDING)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    public RecruiterTeamResponseDto removeMember(Long teamId, Long recruiterId) {
        User actor = getCurrentUser();
        RecruiterTeam team = findTeam(teamId);

        boolean isOwnerOrAdmin = isAdmin(actor) || team.getCreatedBy().getId().equals(actor.getId());
        boolean isSelfLeaving = actor.getId().equals(recruiterId);
        if (!isOwnerOrAdmin && !isSelfLeaving) {
            throw new AccessDeniedException("You do not have permission to remove members from this team");
        }
        if (team.getCreatedBy().getId().equals(recruiterId)) {
            throw new InvalidRequestException("The team creator cannot be removed from their own team");
        }

        RecruiterTeamMember membership = memberRepository.findByTeamIdAndRecruiterId(teamId, recruiterId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter is not a member of this team"));
        memberRepository.delete(membership);

        return mapToDto(team);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserResponseDto> getInvitableRecruiters(Long teamId) {
        User actor = getCurrentUser();
        RecruiterTeam team = findTeam(teamId);
        if (!isAdmin(actor) && !team.getCreatedBy().getId().equals(actor.getId())) {
            throw new AccessDeniedException("Only the team creator or an administrator can view invitable recruiters");
        }

        Set<Long> existingMemberIds = memberRepository.findByTeamIdOrderByJoinedAtAsc(teamId)
                .stream()
                .map(m -> m.getRecruiter().getId())
                .collect(Collectors.toSet());

        Set<Long> pendingInvitedIds = invitationRepository.findByTeamIdOrderByCreatedAtDesc(teamId)
                .stream()
                .filter(inv -> inv.getStatus() == InvitationStatus.PENDING)
                .map(inv -> inv.getInvitedRecruiter().getId())
                .collect(Collectors.toSet());

        return userRepository.findAll().stream()
                .filter(User::isEnabled)
                .filter(u -> hasRole(u, RoleType.ROLE_RECRUITER))
                .filter(u -> !existingMemberIds.contains(u.getId()))
                .filter(u -> !pendingInvitedIds.contains(u.getId()))
                .map(this::mapUserToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> getApprovedTeamIds(Long recruiterId) {
        if (recruiterId == null) {
            return Collections.emptySet();
        }
        return memberRepository.findApprovedTeamIdsByRecruiterId(recruiterId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> getApprovedTeammateIds(Long recruiterId) {
        if (recruiterId == null) {
            return Collections.emptySet();
        }
        Set<Long> ids = new HashSet<>(memberRepository.findApprovedTeammateIds(recruiterId));
        ids.add(recruiterId);
        return ids;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isApprovedMember(Long teamId, Long recruiterId) {
        if (teamId == null || recruiterId == null) {
            return false;
        }
        return memberRepository.findApprovedTeamIdsByRecruiterId(recruiterId).contains(teamId);
    }

    // ---------------------------------------------------------------- helpers

    private RecruiterTeam findTeam(Long teamId) {
        return teamRepository.findById(teamId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter team not found with ID: " + teamId));
    }

    private TeamInvitation findInvitation(Long invitationId) {
        return invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Team invitation not found with ID: " + invitationId));
    }

    private User resolveInvitedUser(TeamInviteRequestDto request) {
        if (request.getRecruiterId() != null) {
            return userRepository.findById(request.getRecruiterId())
                    .orElseThrow(() -> new ResourceNotFoundException("Recruiter not found with ID: " + request.getRecruiterId()));
        }
        String key = request.getRecruiterUsernameOrEmail().trim();
        return userRepository.findByUsername(key)
                .or(() -> userRepository.findByEmail(key))
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter not found: " + key));
    }

    private User getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new AccessDeniedException("Authentication is required");
        }
        return userRepository.findByUsername(auth.getName())
                .orElseThrow(() -> new ResourceNotFoundException("Authenticated user not found: " + auth.getName()));
    }

    private void ensureRecruiterOrAdmin(User user) {
        if (!isAdmin(user) && !hasRole(user, RoleType.ROLE_RECRUITER)) {
            throw new AccessDeniedException("Only recruiters and administrators can manage recruiter teams");
        }
    }

    private static boolean isAdmin(User user) {
        return hasRole(user, RoleType.ROLE_ADMIN);
    }

    private static boolean hasRole(User user, RoleType roleType) {
        return user.getRoles() != null && user.getRoles().stream()
                .anyMatch(r -> r.getName() == roleType);
    }

    private void notifySafely(Long recipientUserId, String message, NotificationType type) {
        if (notificationService == null || recipientUserId == null) {
            return;
        }
        try {
            notificationService.createNotification(recipientUserId, message, type);
        } catch (RuntimeException ex) {
            log.warn("Failed to persist team notification for user {}: {}", recipientUserId, ex.getMessage());
        }
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String fullName(User user) {
        if (user == null) return "Unknown";
        if (user.getFirstName() != null) {
            return user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "");
        }
        return user.getUsername();
    }

    private RecruiterTeamResponseDto mapToDto(RecruiterTeam team) {
        List<RecruiterTeamMemberDto> members = memberRepository.findByTeamIdOrderByJoinedAtAsc(team.getId())
                .stream()
                .map(m -> RecruiterTeamMemberDto.builder()
                        .id(m.getId())
                        .recruiterId(m.getRecruiter().getId())
                        .username(m.getRecruiter().getUsername())
                        .fullName(fullName(m.getRecruiter()))
                        .email(m.getRecruiter().getEmail())
                        .owner(team.getCreatedBy() != null && team.getCreatedBy().getId().equals(m.getRecruiter().getId()))
                        .joinedAt(m.getJoinedAt())
                        .build())
                .toList();

        List<TeamInvitationResponseDto> invitations = invitationRepository.findByTeamIdOrderByCreatedAtDesc(team.getId())
                .stream()
                .map(this::mapInvitationToDto)
                .toList();

        return RecruiterTeamResponseDto.builder()
                .id(team.getId())
                .name(team.getName())
                .description(team.getDescription())
                .createdById(team.getCreatedBy() != null ? team.getCreatedBy().getId() : null)
                .createdByName(fullName(team.getCreatedBy()))
                .status(team.getStatus())
                .submittedForApproval(team.isSubmittedForApproval())
                .active(team.isApproved())
                .reviewedByName(team.getReviewedBy() != null ? fullName(team.getReviewedBy()) : null)
                .reviewedAt(team.getReviewedAt())
                .createdAt(team.getCreatedAt())
                .members(members)
                .invitations(invitations)
                .build();
    }

    private TeamInvitationResponseDto mapInvitationToDto(TeamInvitation inv) {
        return TeamInvitationResponseDto.builder()
                .id(inv.getId())
                .teamId(inv.getTeam() != null ? inv.getTeam().getId() : null)
                .teamName(inv.getTeam() != null ? inv.getTeam().getName() : null)
                .invitedRecruiterId(inv.getInvitedRecruiter() != null ? inv.getInvitedRecruiter().getId() : null)
                .invitedRecruiterUsername(inv.getInvitedRecruiter() != null ? inv.getInvitedRecruiter().getUsername() : null)
                .invitedRecruiterName(fullName(inv.getInvitedRecruiter()))
                .invitedById(inv.getInvitedBy() != null ? inv.getInvitedBy().getId() : null)
                .invitedByName(fullName(inv.getInvitedBy()))
                .status(inv.getStatus())
                .createdAt(inv.getCreatedAt())
                .respondedAt(inv.getRespondedAt())
                .build();
    }

    private UserResponseDto mapUserToDto(User u) {
        return UserResponseDto.builder()
                .id(u.getId())
                .username(u.getUsername())
                .email(u.getEmail())
                .firstName(u.getFirstName())
                .lastName(u.getLastName())
                .enabled(u.isEnabled())
                .roles(u.getRoles().stream().map(r -> r.getName().name()).collect(Collectors.toSet()))
                .createdAt(u.getCreatedAt())
                .build();
    }
}
