package com.rms.repository;

import com.rms.entity.RecruiterTeam;
import com.rms.entity.TeamStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RecruiterTeamRepository extends JpaRepository<RecruiterTeam, Long> {

    boolean existsByNameIgnoreCase(String name);

    List<RecruiterTeam> findAllByOrderByCreatedAtDesc();

    List<RecruiterTeam> findByStatusOrderByCreatedAtDesc(TeamStatus status);

    List<RecruiterTeam> findBySubmittedForApprovalTrueAndStatusOrderByCreatedAtDesc(TeamStatus status);
}
