package com.rms.controller;

import com.rms.config.SecurityConfig;
import com.rms.entity.Role;
import com.rms.entity.RoleType;
import com.rms.entity.User;
import com.rms.exception.GlobalExceptionHandler;
import com.rms.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminUserController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class AdminUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserRepository userRepository;

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("GET /api/admin/users - Admin should list all users")
    void shouldListAllUsersForAdmin() throws Exception {
        User candidate = User.builder()
                .id(2L)
                .username("candidate")
                .email("candidate@hiretrack.com")
                .firstName("Sarah")
                .lastName("Connor")
                .enabled(true)
                .roles(Set.of(Role.builder().name(RoleType.ROLE_CANDIDATE).build()))
                .build();

        when(userRepository.findAll()).thenReturn(List.of(candidate));

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].username").value("candidate"))
                .andExpect(jsonPath("$[0].enabled").value(true));
    }

    @Test
    @WithMockUser(username = "recruiter", roles = "RECRUITER")
    @DisplayName("GET /api/admin/users - Recruiter should be forbidden (403)")
    void shouldForbidRecruiterFromListingAdminUsers() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("PUT /api/admin/users/{id}/toggle-status - Admin can disable another user")
    void shouldToggleUserStatusForAdmin() throws Exception {
        User candidate = User.builder()
                .id(2L)
                .username("candidate")
                .email("candidate@hiretrack.com")
                .enabled(true)
                .roles(Set.of(Role.builder().name(RoleType.ROLE_CANDIDATE).build()))
                .build();

        when(userRepository.findById(2L)).thenReturn(Optional.of(candidate));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(put("/api/admin/users/2/toggle-status").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    @DisplayName("PUT /api/admin/users/{id}/toggle-status - Admin cannot disable own account")
    void shouldPreventAdminFromDisablingOwnAccount() throws Exception {
        User admin = User.builder()
                .id(1L)
                .username("admin")
                .email("admin@hiretrack.com")
                .enabled(true)
                .roles(Set.of(Role.builder().name(RoleType.ROLE_ADMIN).build()))
                .build();

        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        mockMvc.perform(put("/api/admin/users/1/toggle-status").with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Administrators cannot disable their own account"));
    }
}
