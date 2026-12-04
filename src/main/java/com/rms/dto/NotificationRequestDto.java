package com.rms.dto;

import com.rms.entity.NotificationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Request payload for creating an in-app notification for a user.
 * type is optional and defaults to NotificationType.GENERAL.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationRequestDto {

    @NotNull(message = "Recipient user ID is required")
    private Long recipientId;

    @NotBlank(message = "Notification message is required")
    @Size(max = 500, message = "Notification message must not exceed 500 characters")
    private String message;

    private NotificationType type;

    private Long interviewId;
}
