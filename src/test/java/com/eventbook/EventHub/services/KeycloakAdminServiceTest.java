package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.DTOs.RegisterRequestDto;
import com.eventbook.EventHub.domain.entity.Role;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.exceptions.UserAlreadyExistsException;
import com.eventbook.EventHub.repositories.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.HttpClientErrorException;

import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KeycloakAdminServiceTest {
    @Mock UserRepository userRepository;
    @Mock RestTemplate restTemplate;
    @InjectMocks KeycloakAdminService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "serverUrl", "http://localhost:9090");
        ReflectionTestUtils.setField(service, "targetRealm", "event-ticket-platform");
        ReflectionTestUtils.setField(service, "adminUsername", "admin");
        ReflectionTestUtils.setField(service, "adminPassword", "secret");
    }

    @Test
    void existingLocalEmailIsRejectedBeforeCallingKeycloak() {
        RegisterRequestDto request = registration("existing@example.com");
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.of(new User()));

        assertThrows(UserAlreadyExistsException.class, () -> service.registerUser(request));

        verifyNoInteractions(restTemplate);
        verify(userRepository, never()).save(any());
    }

    @Test
    void keycloakConflictNeverResetsExistingUsersPassword() {
        RegisterRequestDto request = registration("existing@example.com");
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.postForEntity(
                eq("http://localhost:9090/admin/realms/event-ticket-platform/users"),
                any(HttpEntity.class), eq(String.class)))
                .thenThrow(new HttpClientErrorException(HttpStatus.CONFLICT));

        assertThrows(UserAlreadyExistsException.class, () -> service.registerUser(request));

        verify(restTemplate, never()).put(any(String.class), any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void missingCreationLocationNeverResetsAnyPassword() {
        RegisterRequestDto request = registration("new@example.com");
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.postForEntity(
                eq("http://localhost:9090/admin/realms/event-ticket-platform/users"),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.status(HttpStatus.CREATED).build());

        assertThrows(IllegalStateException.class, () -> service.registerUser(request));

        verify(restTemplate, never()).put(any(String.class), any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void successfulRegistrationUsesOnlyNewIdAndLeavesEmailUnverified() {
        RegisterRequestDto request = registration("new@example.com");
        UUID newId = UUID.randomUUID();
        String usersUrl = "http://localhost:9090/admin/realms/event-ticket-platform/users";
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.postForEntity(eq(usersUrl), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.created(URI.create(usersUrl + "/" + newId)).build());
        when(restTemplate.exchange(
                eq("http://localhost:9090/admin/realms/event-ticket-platform/roles/ROLE_ATTENDEE"),
                eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"attendee-role\",\"name\":\"ROLE_ATTENDEE\"}"));
        when(restTemplate.postForEntity(
                eq(usersUrl + "/" + newId + "/role-mappings/realm"),
                any(HttpEntity.class), eq(Void.class)))
                .thenReturn(ResponseEntity.noContent().build());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        User created = service.registerUser(request);

        assertEquals(newId, created.getId());
        verify(restTemplate).put(eq(usersUrl + "/" + newId + "/reset-password"), any(HttpEntity.class));
        verify(restTemplate).postForEntity(eq(usersUrl),
                org.mockito.ArgumentMatchers.argThat(entity ->
                        !new org.json.JSONObject((String) ((HttpEntity<?>) entity).getBody())
                                .getBoolean("emailVerified")),
                eq(String.class));
    }

    private RegisterRequestDto registration(String email) {
        return RegisterRequestDto.builder()
                .name("New User")
                .email(email)
                .password("test-password")
                .role(Role.ROLE_ATTENDEE)
                .build();
    }

    @Test
    void updatesKeycloakRoleBeforeSavingLocalRole() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setRole(Role.ROLE_ATTENDEE);
        String mappingUrl = "http://localhost:9090/admin/realms/event-ticket-platform/users/"
                + userId + "/role-mappings/realm";
        String roleUrl = "http://localhost:9090/admin/realms/event-ticket-platform/roles/ROLE_STAFF";
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(restTemplate.postForEntity(
                eq("http://localhost:9090/realms/master/protocol/openid-connect/token"),
                any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.exchange(eq(mappingUrl), eq(HttpMethod.GET),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("[{\"id\":\"old-role\",\"name\":\"ROLE_ATTENDEE\"}]"));
        when(restTemplate.exchange(eq(roleUrl), eq(HttpMethod.GET),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"staff-role\",\"name\":\"ROLE_STAFF\"}"));
        when(restTemplate.exchange(eq(mappingUrl), eq(HttpMethod.DELETE),
                any(HttpEntity.class), eq(Void.class)))
                .thenReturn(ResponseEntity.noContent().build());
        when(restTemplate.postForEntity(eq(mappingUrl), any(HttpEntity.class), eq(Void.class)))
                .thenReturn(ResponseEntity.noContent().build());
        when(userRepository.save(user)).thenReturn(user);

        User updated = service.updateUserRole(userId, Role.ROLE_STAFF).orElseThrow();

        assertEquals(Role.ROLE_STAFF, updated.getRole());
        verify(restTemplate).exchange(eq(mappingUrl), eq(HttpMethod.DELETE),
                any(HttpEntity.class), eq(Void.class));
        verify(restTemplate).postForEntity(eq(mappingUrl), any(HttpEntity.class), eq(Void.class));
        verify(userRepository).save(user);
    }

    @Test
    void doesNotChangeLocalRoleWhenKeycloakTokenCannotBeObtained() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setRole(Role.ROLE_ATTENDEE);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenThrow(new IllegalStateException("Keycloak unavailable"));

        assertThrows(IllegalStateException.class,
                () -> service.updateUserRole(userId, Role.ROLE_STAFF));
        assertEquals(Role.ROLE_ATTENDEE, user.getRole());
        verify(userRepository, never()).save(any());
    }

    @Test
    void restoresPreviousRoleWhenAssigningNewRoleFails() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setRole(Role.ROLE_ATTENDEE);
        String mappingUrl = "http://localhost:9090/admin/realms/event-ticket-platform/users/"
                + userId + "/role-mappings/realm";
        String roleUrl = "http://localhost:9090/admin/realms/event-ticket-platform/roles/ROLE_STAFF";
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.exchange(eq(mappingUrl), eq(HttpMethod.GET),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("[{\"id\":\"old-role\",\"name\":\"ROLE_ATTENDEE\"}]"));
        when(restTemplate.exchange(eq(roleUrl), eq(HttpMethod.GET),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"staff-role\",\"name\":\"ROLE_STAFF\"}"));
        when(restTemplate.exchange(eq(mappingUrl), eq(HttpMethod.DELETE),
                any(HttpEntity.class), eq(Void.class)))
                .thenReturn(ResponseEntity.noContent().build());
        when(restTemplate.postForEntity(eq(mappingUrl), any(HttpEntity.class), eq(Void.class)))
                .thenThrow(new IllegalStateException("Keycloak assignment failed"))
                .thenReturn(ResponseEntity.noContent().build());

        assertThrows(IllegalStateException.class,
                () -> service.updateUserRole(userId, Role.ROLE_STAFF));

        assertEquals(Role.ROLE_ATTENDEE, user.getRole());
        verify(restTemplate, times(2)).postForEntity(
                eq(mappingUrl), any(HttpEntity.class), eq(Void.class));
        verify(userRepository, never()).save(any());
    }

    @Test
    void deletesKeycloakUserWhenSettingPasswordFails() {
        RegisterRequestDto request = registration("half1@example.com");
        UUID newId = UUID.randomUUID();
        String usersUrl = "http://localhost:9090/admin/realms/event-ticket-platform/users";
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.postForEntity(eq(usersUrl), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.created(URI.create(usersUrl + "/" + newId)).build());
        doThrow(new RuntimeException("Keycloak password error"))
                .when(restTemplate).put(eq(usersUrl + "/" + newId + "/reset-password"), any(HttpEntity.class));

        assertThrows(IllegalStateException.class, () -> service.registerUser(request));

        verify(restTemplate).exchange(eq(usersUrl + "/" + newId), eq(HttpMethod.DELETE),
                any(HttpEntity.class), eq(Void.class));
        verify(userRepository, never()).save(any());
    }

    @Test
    void deletesKeycloakUserWhenRoleAssignmentFails() {
        RegisterRequestDto request = registration("half2@example.com");
        UUID newId = UUID.randomUUID();
        String usersUrl = "http://localhost:9090/admin/realms/event-ticket-platform/users";
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.postForEntity(eq(usersUrl), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.created(URI.create(usersUrl + "/" + newId)).build());
        when(restTemplate.exchange(
                eq("http://localhost:9090/admin/realms/event-ticket-platform/roles/ROLE_ATTENDEE"),
                eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenThrow(new RuntimeException("Role lookup failed"));

        assertThrows(IllegalStateException.class, () -> service.registerUser(request));

        verify(restTemplate).exchange(eq(usersUrl + "/" + newId), eq(HttpMethod.DELETE),
                any(HttpEntity.class), eq(Void.class));
        verify(userRepository, never()).save(any());
    }

    @Test
    void deletesKeycloakUserWhenLocalDatabaseSaveFails() {
        RegisterRequestDto request = registration("half3@example.com");
        UUID newId = UUID.randomUUID();
        String usersUrl = "http://localhost:9090/admin/realms/event-ticket-platform/users";
        when(userRepository.findByEmail(request.getEmail())).thenReturn(Optional.empty());
        when(restTemplate.postForEntity(any(String.class), any(HttpEntity.class), eq(Map.class)))
                .thenReturn(ResponseEntity.ok(Map.of("access_token", "admin-token")));
        when(restTemplate.postForEntity(eq(usersUrl), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.created(URI.create(usersUrl + "/" + newId)).build());
        when(restTemplate.exchange(
                eq("http://localhost:9090/admin/realms/event-ticket-platform/roles/ROLE_ATTENDEE"),
                eq(HttpMethod.GET), any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"id\":\"attendee-role\",\"name\":\"ROLE_ATTENDEE\"}"));
        when(restTemplate.postForEntity(
                eq(usersUrl + "/" + newId + "/role-mappings/realm"),
                any(HttpEntity.class), eq(Void.class)))
                .thenReturn(ResponseEntity.noContent().build());
        when(userRepository.save(any(User.class))).thenThrow(new RuntimeException("DB constraint failure"));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.registerUser(request));
        assertEquals("DB constraint failure", ex.getMessage());

        verify(restTemplate).exchange(eq(usersUrl + "/" + newId), eq(HttpMethod.DELETE),
                any(HttpEntity.class), eq(Void.class));
    }
}
