package com.rms;

import com.rms.dto.NotificationRequestDto;
import com.rms.dto.NotificationResponseDto;
import com.rms.entity.Notification;
import com.rms.entity.NotificationType;
import com.rms.entity.User;
import com.rms.repository.NotificationRepository;
import com.rms.repository.UserRepository;
import com.rms.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks private NotificationServiceImpl notificationService;

    private User candidate;
    private Notification unreadNotification;

    @BeforeEach
    void setUp() {
        candidate = User.builder()
                .id(1L).username("alice").email("alice@hiretrack.com")
                .firstName("Alice").lastName("Rahman").build();

        unreadNotification = Notification.builder()
                .id(15L)
                .recipient(candidate)
                .message("Your interview has been scheduled.")
                .read(false)
                .type(NotificationType.INTERVIEW_SCHEDULED)
                .createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    @DisplayName("Should create a new unread notification for an existing recipient")
    void createNotification_persistsUnreadRecord() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(candidate));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification saved = inv.getArgument(0);
            saved.setId(15L);
            return saved;
        });

        NotificationResponseDto created = notificationService.createNotification(NotificationRequestDto.builder()
                .recipientId(1L)
                .message("Your interview has been scheduled.")
                .type(NotificationType.INTERVIEW_SCHEDULED)
                .build());

        assertThat(created.getId()).isEqualTo(15L);
        assertThat(created.getRecipientId()).isEqualTo(1L);
        assertThat(created.getRead()).isFalse();
        assertThat(created.getType()).isEqualTo(NotificationType.INTERVIEW_SCHEDULED);
    }

    @Test
    @DisplayName("Should retrieve only unread notifications for a user")
    void retrieveUnreadNotifications_returnsUnreadList() {
        when(userRepository.existsById(1L)).thenReturn(true);
        when(notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(unreadNotification));

        List<NotificationResponseDto> unread = notificationService.getUnreadNotificationsForUser(1L);

        assertThat(unread).hasSize(1);
        assertThat(unread.get(0).getId()).isEqualTo(15L);
        assertThat(unread.get(0).getRead()).isFalse();
    }

    @Test
    @DisplayName("Should mark notification as read for its owner and deny other users")
    void markAsRead_updatesOwnerNotificationAndBlocksOthers() {
        when(notificationRepository.findById(15L)).thenReturn(Optional.of(unreadNotification));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> notificationService.markAsRead(15L, 99L))
                .isInstanceOf(AccessDeniedException.class);
        verify(notificationRepository, never()).save(any());

        NotificationResponseDto updated = notificationService.markAsRead(15L, 1L);
        assertThat(updated.getRead()).isTrue();
        verify(notificationRepository).save(unreadNotification);
    }
}
