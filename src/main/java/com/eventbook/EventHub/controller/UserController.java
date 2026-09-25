package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.domain.DTOs.UserRoleResponseDto;
import com.eventbook.EventHub.domain.entity.Role;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.services.KeycloakAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final KeycloakAdminService keycloakAdminService;

    /**
     * Endpoint to allow an Admin to update a User's role (e.g. promote ATTENDEE to ORGANIZER).
     */
    @PutMapping("/{userId}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserRoleResponseDto> updateUserRole(
            @PathVariable UUID userId,
            @RequestParam Role role) {

        return keycloakAdminService.updateUserRole(userId, role)
                .map(updatedUser -> ResponseEntity.ok(new UserRoleResponseDto(
                        updatedUser.getId(), updatedUser.getName(),
                        updatedUser.getEmail(), updatedUser.getRole())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
