package com.rms.repository;

import com.rms.entity.InvitationStatus;
import com.rms.entity.TeamInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, Long> {

    boolean existsByTeamIdAndInvitedRecruiterIdAndStatus(Long teamId, Long invitedRecruiterId, InvitationStatus status);

    List<TeamInvitation> findByInvitedRecruiterIdAndStatusOrderByCreatedAtDesc(Long invitedRecruiterId, InvitationStatus status);

    List<TeamInvitation> findByTeamIdOrderByCreatedAtDesc(Long teamId);
}
