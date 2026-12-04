package com.rms.service;

import com.rms.dto.NotificationRequestDto;
import com.rms.dto.NotificationResponseDto;
import com.rms.entity.NotificationType;

import java.util.List;

public interface NotificationService {

    /** Create and persist a new notification from a validated request DTO. */
    NotificationResponseDto createNotification(NotificationRequestDto request);

    /** Convenience overload for triggering notifications from other services. */
    NotificationResponseDto createNotification(Long recipientId, String message, NotificationType type);

    /** Overload including related interview ID for interview lifecycle notifications. */
    default NotificationResponseDto createNotification(Long recipientId, String message, NotificationType type, Long interviewId) {
        return createNotification(recipientId, message, type);
    }

    /** Retrieve all notifications for a user, newest first. */
    List<NotificationResponseDto> getNotificationsForUser(Long userId);

    /** Retrieve only unread notifications for a user, newest first. */
    List<NotificationResponseDto> getUnreadNotificationsForUser(Long userId);

    /** Count unread notifications for a user (e.g. navbar badge). */
    long getUnreadCount(Long userId);

    /** Mark a single notification as read (only permitted for its recipient). */
    NotificationResponseDto markAsRead(Long notificationId, Long userId);

    /** Mark all unread notifications for a user as read; returns how many were updated. */
    int markAllAsRead(Long userId);
}
