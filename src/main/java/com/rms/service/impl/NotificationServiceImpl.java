package com.rms.service.impl;

import com.rms.dto.NotificationRequestDto;
import com.rms.dto.NotificationResponseDto;
import com.rms.entity.Notification;
import com.rms.entity.NotificationType;
import com.rms.entity.User;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.NotificationRepository;
import com.rms.repository.UserRepository;
import com.rms.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class NotificationServiceImpl implements NotificationService {

    public static final int MAX_MESSAGE_LENGTH = 500;

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    @Override
    public NotificationResponseDto createNotification(NotificationRequestDto request) {
        if (request == null) {
            throw new InvalidRequestException("Notification details are required");
        }
        return createNotification(request.getRecipientId(), request.getMessage(), request.getType(), request.getInterviewId());
    }

    @Override
    public NotificationResponseDto createNotification(Long recipientId, String message, NotificationType type) {
        return createNotification(recipientId, message, type, null);
    }

    @Override
    public NotificationResponseDto createNotification(Long recipientId, String message, NotificationType type, Long interviewId) {
        if (recipientId == null) {
            throw new InvalidRequestException("Recipient user ID is required");
        }
        String trimmedMessage = trimToNull(message);
        if (trimmedMessage == null) {
            throw new InvalidRequestException("Notification message cannot be empty");
        }
        if (trimmedMessage.length() > MAX_MESSAGE_LENGTH) {
            throw new InvalidRequestException("Notification message must not exceed " + MAX_MESSAGE_LENGTH + " characters");
        }

        User recipient = userRepository.findById(recipientId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + recipientId));

        Notification notification = Notification.builder()
                .recipient(recipient)
                .message(trimmedMessage)
                .read(false)
                .type(type != null ? type : NotificationType.GENERAL)
                .interviewId(interviewId)
                .build();

        return mapToDto(notificationRepository.save(notification));
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponseDto> getNotificationsForUser(Long userId) {
        ensureUserExists(userId);
        return notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponseDto> getUnreadNotificationsForUser(Long userId) {
        ensureUserExists(userId);
        return notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(userId)
                .stream()
                .map(this::mapToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long getUnreadCount(Long userId) {
        ensureUserExists(userId);
        return notificationRepository.countByRecipientIdAndReadFalse(userId);
    }

    @Override
    public NotificationResponseDto markAsRead(Long notificationId, Long userId) {
        if (notificationId == null) {
            throw new InvalidRequestException("Notification ID is required");
        }
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }

        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found with ID: " + notificationId));

        if (notification.getRecipient() == null || !userId.equals(notification.getRecipient().getId())) {
            throw new AccessDeniedException("You do not have permission to update another user's notification");
        }

        if (!Boolean.TRUE.equals(notification.getRead())) {
            notification.setRead(true);
            notification = notificationRepository.save(notification);
        }

        return mapToDto(notification);
    }

    @Override
    public int markAllAsRead(Long userId) {
        ensureUserExists(userId);

        List<Notification> unread = notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(userId);
        if (unread.isEmpty()) {
            return 0;
        }

        for (Notification notification : unread) {
            notification.setRead(true);
        }
        notificationRepository.saveAll(unread);
        return unread.size();
    }

    // ---------------------------------------------------------------- helpers

    private void ensureUserExists(Long userId) {
        if (userId == null) {
            throw new InvalidRequestException("User ID is required");
        }
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found with ID: " + userId);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String fullName(User user) {
        if (user == null) {
            return "Unknown";
        }
        if (user.getFirstName() != null) {
            return user.getFirstName() + (user.getLastName() != null ? " " + user.getLastName() : "");
        }
        return user.getUsername();
    }

    private NotificationResponseDto mapToDto(Notification n) {
        User recipient = n.getRecipient();
        return NotificationResponseDto.builder()
                .id(n.getId())
                .recipientId(recipient != null ? recipient.getId() : null)
                .recipientUsername(recipient != null ? recipient.getUsername() : null)
                .recipientFullName(fullName(recipient))
                .message(n.getMessage())
                .read(n.getRead())
                .type(n.getType())
                .interviewId(n.getInterviewId())
                .createdAt(n.getCreatedAt())
                .build();
    }
}
