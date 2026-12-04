package com.rms.service;

import com.rms.dto.NotificationRequestDto;
import com.rms.dto.NotificationResponseDto;
import com.rms.entity.Notification;
import com.rms.entity.NotificationType;
import com.rms.entity.User;
import com.rms.exception.InvalidRequestException;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.NotificationRepository;
import com.rms.repository.UserRepository;
import com.rms.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.BeforeEach;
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
class NotificationServiceImplTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks private NotificationServiceImpl notificationService;

    private User candidate;
    private Notification unreadOne;
    private Notification unreadTwo;

    @BeforeEach
    void setUp() {
        candidate = User.builder()
                .id(1L)
                .username("ana")
                .email("ana@test.com")
                .firstName("Ana")
                .lastName("Roy")
                .build();

        unreadOne = Notification.builder()
                .id(10L)
                .recipient(candidate)
                .message("Your interview has been scheduled for tomorrow at 10:00.")
                .read(false)
                .type(NotificationType.INTERVIEW_SCHEDULED)
                .createdAt(LocalDateTime.now().minusHours(1))
                .build();

        unreadTwo = Notification.builder()
                .id(11L)
                .recipient(candidate)
                .message("Your interview time was updated.")
                .read(false)
                .type(NotificationType.INTERVIEW_RESCHEDULED)
                .createdAt(LocalDateTime.now())
                .build();
    }

    @Test
    void createNotification_savesUnreadNotificationAndDefaultsTypeToGeneral() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(candidate));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(100L);
            return n;
        });

        NotificationRequestDto request = NotificationRequestDto.builder()
                .recipientId(1L)
                .message("  Interview scheduled!  ")
                .type(null)
                .build();

        NotificationResponseDto result = notificationService.createNotification(request);

        assertThat(result.getId()).isEqualTo(100L);
        assertThat(result.getRecipientId()).isEqualTo(1L);
        assertThat(result.getRecipientFullName()).isEqualTo("Ana Roy");
        assertThat(result.getMessage()).isEqualTo("Interview scheduled!");
        assertThat(result.getRead()).isFalse();
        assertThat(result.getType()).isEqualTo(NotificationType.GENERAL);
    }

    @Test
    void createNotification_rejectsBlankOverlongOrMissingRecipient() {
        assertThatThrownBy(() -> notificationService.createNotification(null))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> notificationService.createNotification(null, "Hi", NotificationType.GENERAL))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> notificationService.createNotification(1L, "   ", NotificationType.GENERAL))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> notificationService.createNotification(1L, "a".repeat(501), NotificationType.GENERAL))
                .isInstanceOf(InvalidRequestException.class);

        when(userRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> notificationService.createNotification(99L, "Valid message", NotificationType.GENERAL))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getNotificationsForUser_returnsAllSortedNewestFirst() {
        when(userRepository.existsById(1L)).thenReturn(true);
        when(notificationRepository.findByRecipientIdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(unreadTwo, unreadOne));

        List<NotificationResponseDto> results = notificationService.getNotificationsForUser(1L);

        assertThat(results).hasSize(2);
        assertThat(results.get(0).getId()).isEqualTo(11L);
        assertThat(results.get(1).getId()).isEqualTo(10L);
    }

    @Test
    void getUnreadNotificationsForUser_andUnreadCount() {
        when(userRepository.existsById(1L)).thenReturn(true);
        when(notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(unreadTwo));
        when(notificationRepository.countByRecipientIdAndReadFalse(1L)).thenReturn(1L);

        assertThat(notificationService.getUnreadNotificationsForUser(1L)).hasSize(1);
        assertThat(notificationService.getUnreadCount(1L)).isEqualTo(1L);
    }

    @Test
    void getNotificationsForUser_throwsWhenUserNotFound() {
        when(userRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> notificationService.getNotificationsForUser(99L))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> notificationService.getUnreadNotificationsForUser(99L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void markAsRead_marksNotificationReadForOwner() {
        when(notificationRepository.findById(10L)).thenReturn(Optional.of(unreadOne));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        NotificationResponseDto result = notificationService.markAsRead(10L, 1L);

        assertThat(result.getRead()).isTrue();
        verify(notificationRepository).save(unreadOne);
    }

    @Test
    void markAsRead_isIdempotentWhenAlreadyRead() {
        unreadOne.setRead(true);
        when(notificationRepository.findById(10L)).thenReturn(Optional.of(unreadOne));

        NotificationResponseDto result = notificationService.markAsRead(10L, 1L);

        assertThat(result.getRead()).isTrue();
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAsRead_forbidsAnotherUser() {
        when(notificationRepository.findById(10L)).thenReturn(Optional.of(unreadOne));

        assertThatThrownBy(() -> notificationService.markAsRead(10L, 2L))
                .isInstanceOf(AccessDeniedException.class);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAsRead_throwsWhenNotificationMissing() {
        when(notificationRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markAsRead(999L, 1L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void markAllAsRead_marksAllUnreadAndReturnsCount() {
        when(userRepository.existsById(1L)).thenReturn(true);
        when(notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(unreadOne, unreadTwo));

        int updated = notificationService.markAllAsRead(1L);

        assertThat(updated).isEqualTo(2);
        assertThat(unreadOne.getRead()).isTrue();
        assertThat(unreadTwo.getRead()).isTrue();
        verify(notificationRepository).saveAll(List.of(unreadOne, unreadTwo));
    }

    @Test
    void markAllAsRead_returnsZeroWhenNoUnreadExist() {
        when(userRepository.existsById(1L)).thenReturn(true);
        when(notificationRepository.findByRecipientIdAndReadFalseOrderByCreatedAtDesc(1L))
                .thenReturn(List.of());

        assertThat(notificationService.markAllAsRead(1L)).isZero();
        verify(notificationRepository, never()).saveAll(any());
    }
}
