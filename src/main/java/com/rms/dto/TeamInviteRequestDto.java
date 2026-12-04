package com.rms.dto;

import lombok.*;

/**
 * Invite a registered recruiter to join a team, identified either by recruiterId
 * or by username/email.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TeamInviteRequestDto {

    private Long recruiterId;
    private String recruiterUsernameOrEmail;
}
