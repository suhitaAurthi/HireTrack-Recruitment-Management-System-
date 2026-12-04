package com.rms.dto;

import com.rms.entity.TeamStatus;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecruiterTeamResponseDto {

    private Long id;
    private String name;
    private String description;

    private Long createdById;
    private String createdByName;

    private TeamStatus status;
    private boolean submittedForApproval;
    private boolean active;

    private String reviewedByName;
    private LocalDateTime reviewedAt;
    private LocalDateTime createdAt;

    private List<RecruiterTeamMemberDto> members;
    private List<TeamInvitationResponseDto> invitations;
}
