package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.Config.JpaConfiguration;
import com.eventbook.EventHub.Config.JwtAuthenticationConverter;
import com.eventbook.EventHub.Config.SecurityConfig;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.Role;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.filters.RateLimiterFilter;
import com.eventbook.EventHub.filters.UserProvisioningFilter;
import com.eventbook.EventHub.services.KeycloakAdminService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        value = UserController.class,
        excludeFilters = @ComponentScan.Filter(
                type = FilterType.ASSIGNABLE_TYPE,
                classes = JpaConfiguration.class))
@Import(SecurityConfig.class)
class UserControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean KeycloakAdminService keycloakAdminService;
    @MockitoBean UserProvisioningFilter userProvisioningFilter;
    @MockitoBean RateLimiterFilter rateLimiterFilter;
    @MockitoBean JwtAuthenticationConverter jwtAuthenticationConverter;

    @BeforeEach
    void allowCustomFiltersToContinue() throws Exception {
        doAnswer(invocation -> {
            FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(userProvisioningFilter).doFilter(any(), any(), any());
        doAnswer(invocation -> {
            FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(rateLimiterFilter).doFilter(any(), any(), any());
    }

    @Test
    void roleUpdateReturnsOnlyUserFieldsEvenWhenEntityHasCircularEventRelationship() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setName("Organizer");
        user.setEmail("organizer@example.com");
        Event event = new Event();
        event.setOrganizer(user);
        user.getOrganizedEvents().add(event);
        when(keycloakAdminService.updateUserRole(userId, Role.ROLE_ORGANIZER))
                .thenAnswer(invocation -> {
                    user.setRole(Role.ROLE_ORGANIZER);
                    return Optional.of(user);
                });

        mockMvc.perform(put("/api/v1/users/{userId}/role", userId)
                        .param("role", "ROLE_ORGANIZER")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.name").value("Organizer"))
                .andExpect(jsonPath("$.email").value("organizer@example.com"))
                .andExpect(jsonPath("$.role").value("ROLE_ORGANIZER"))
                .andExpect(jsonPath("$.organizedEvents").doesNotExist())
                .andExpect(jsonPath("$.attendingEvents").doesNotExist())
                .andExpect(jsonPath("$.staffingEvents").doesNotExist());
    }

    @Test
    void nonAdminCannotUpdateRole() throws Exception {
        UUID userId = UUID.randomUUID();
        mockMvc.perform(put("/api/v1/users/{userId}/role", userId)
                        .param("role", "ROLE_ORGANIZER")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ATTENDEE"))))
                .andExpect(status().isForbidden());
        verify(keycloakAdminService, never()).updateUserRole(any(), any());
    }
}
