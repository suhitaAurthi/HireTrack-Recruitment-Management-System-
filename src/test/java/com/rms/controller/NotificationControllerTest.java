package com.rms.controller;

import com.rms.config.SecurityConfig;
import com.rms.dto.NotificationResponseDto;
import com.rms.entity.NotificationType;
import com.rms.entity.User;
import com.rms.exception.GlobalExceptionHandler;
import com.rms.exception.ResourceNotFoundException;
import com.rms.repository.UserRepository;
import com.rms.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = NotificationController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private NotificationService notificationService;

    @MockBean
    private UserRepository userRepository;

    private User currentUser;
    private NotificationResponseDto unreadDto;
    private NotificationResponseDto readDto;

    @BeforeEach
    void setUp() {
        currentUser = User.builder()
                .id(1L)
                .username("ana")
                .email("ana@test.com")
                .firstName("Ana")
                .lastName("Roy")
                .build();

        unreadDto = NotificationResponseDto.builder()
                .id(10L)
                .recipientId(1L)
                .recipientUsername("ana")
                .recipientFullName("Ana Roy")
                .message("Your interview has been scheduled for \"Backend Engineer\".")
                .read(false)
                .type(NotificationType.INTERVIEW_SCHEDULED)
                .createdAt(LocalDateTime.now())
                .build();

        readDto = NotificationResponseDto.builder()
                .id(11L)
                .recipientId(1L)
                .recipientUsername("ana")
                .recipientFullName("Ana Roy")
                .message("Your application status has been updated.")
                .read(true)
                .type(NotificationType.APPLICATION_STATUS_CHANGED)
                .createdAt(LocalDateTime.now().minusDays(1))
                .build();
    }

    @Test
    @DisplayName("GET /api/notifications - Anonymous user gets 401")
    void shouldRejectAnonymous() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    @DisplayName("GET /api/notifications - Authenticated user views all their notifications")
    void shouldGetAllNotificationsForCurrentUser() throws Exception {
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.getNotificationsForUser(1L)).thenReturn(List.of(unreadDto, readDto));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(10))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[1].id").value(11))
                .andExpect(jsonPath("$[1].read").value(true));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    @DisplayName("GET /api/notifications/unread - Authenticated user views unread notifications")
    void shouldGetUnreadNotifications() throws Exception {
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.getUnreadNotificationsForUser(1L)).thenReturn(List.of(unreadDto));

        mockMvc.perform(get("/api/notifications/unread"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(10))
                .andExpect(jsonPath("$[0].read").value(false));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    @DisplayName("GET /api/notifications/unread/count - Returns unread count")
    void shouldGetUnreadCount() throws Exception {
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.getUnreadCount(1L)).thenReturn(3L);

        mockMvc.perform(get("/api/notifications/unread/count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    @DisplayName("PUT /api/notifications/{id}/read - Marks notification as read")
    void shouldMarkNotificationAsRead() throws Exception {
        unreadDto.setRead(true);
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.markAsRead(10L, 1L)).thenReturn(unreadDto);

        mockMvc.perform(put("/api/notifications/10/read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.read").value(true));
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    @DisplayName("PUT /api/notifications/{id}/read - Attempting to mark another user's notification returns 403")
    void shouldReturn403WhenMarkingAnotherUsersNotification() throws Exception {
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.markAsRead(99L, 1L))
                .thenThrow(new AccessDeniedException("You do not have permission"));

        mockMvc.perform(put("/api/notifications/99/read"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "ana", roles = "CANDIDATE")
    @DisplayName("PUT /api/notifications/{id}/read - Missing notification returns 404")
    void shouldReturn404WhenNotificationMissing() throws Exception {
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.markAsRead(999L, 1L))
                .thenThrow(new ResourceNotFoundException("Notification not found"));

        mockMvc.perform(put("/api/notifications/999/read"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = "ana", roles = "RECRUITER")
    @DisplayName("PUT /api/notifications/read-all - Marks all unread notifications as read")
    void shouldMarkAllAsRead() throws Exception {
        when(userRepository.findByUsername("ana")).thenReturn(Optional.of(currentUser));
        when(notificationService.markAllAsRead(1L)).thenReturn(4);

        mockMvc.perform(put("/api/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updatedCount").value(4));
    }
}
