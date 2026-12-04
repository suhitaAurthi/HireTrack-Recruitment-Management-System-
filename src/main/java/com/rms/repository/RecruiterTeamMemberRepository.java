package com.rms.repository;

import com.rms.entity.RecruiterTeamMember;
import com.rms.entity.TeamStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
public interface RecruiterTeamMemberRepository extends JpaRepository<RecruiterTeamMember, Long> {

    boolean existsByTeamIdAndRecruiterId(Long teamId, Long recruiterId);

    Optional<RecruiterTeamMember> findByTeamIdAndRecruiterId(Long teamId, Long recruiterId);

    List<RecruiterTeamMember> findByTeamIdOrderByJoinedAtAsc(Long teamId);

    List<RecruiterTeamMember> findByRecruiterId(Long recruiterId);

    List<RecruiterTeamMember> findByRecruiterIdAndTeamStatus(Long recruiterId, TeamStatus status);

    @Query("SELECT DISTINCT m.team.id FROM RecruiterTeamMember m " +
           "WHERE m.recruiter.id = :recruiterId AND m.team.status = com.rms.entity.TeamStatus.APPROVED")
    Set<Long> findApprovedTeamIdsByRecruiterId(@Param("recruiterId") Long recruiterId);

    @Query("SELECT DISTINCT m2.recruiter.id FROM RecruiterTeamMember m1 " +
           "JOIN RecruiterTeamMember m2 ON m1.team.id = m2.team.id " +
           "WHERE m1.recruiter.id = :recruiterId AND m1.team.status = com.rms.entity.TeamStatus.APPROVED")
    Set<Long> findApprovedTeammateIds(@Param("recruiterId") Long recruiterId);

    @Query("SELECT DISTINCT m.recruiter.id FROM RecruiterTeamMember m " +
           "WHERE m.team.id = :teamId AND m.team.status = com.rms.entity.TeamStatus.APPROVED")
    Set<Long> findApprovedMemberIdsByTeamId(@Param("teamId") Long teamId);
}
