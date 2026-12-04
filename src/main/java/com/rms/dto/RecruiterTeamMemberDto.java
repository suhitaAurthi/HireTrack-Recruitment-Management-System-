package com.rms.dto;

import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecruiterTeamMemberDto {

    private Long id;
    private Long recruiterId;
    private String username;
    private String fullName;
    private String email;
    private boolean owner;
    private LocalDateTime joinedAt;
}
