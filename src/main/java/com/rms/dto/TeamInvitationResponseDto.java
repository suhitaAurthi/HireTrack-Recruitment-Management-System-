package com.rms.dto;

import com.rms.entity.InvitationStatus;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TeamInvitationResponseDto {

    private Long id;
    private Long teamId;
    private String teamName;
    private Long invitedRecruiterId;
    private String invitedRecruiterUsername;
    private String invitedRecruiterName;
    private Long invitedById;
    private String invitedByName;
    private InvitationStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime respondedAt;
}
