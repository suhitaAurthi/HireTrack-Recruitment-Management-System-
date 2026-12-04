package com.rms.dto;

import com.rms.entity.NotificationType;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationResponseDto {

    private Long id;
    private Long recipientId;
    private String recipientUsername;
    private String recipientFullName;
    private String message;
    private Boolean read;
    private NotificationType type;
    private Long interviewId;
    private LocalDateTime createdAt;
}
