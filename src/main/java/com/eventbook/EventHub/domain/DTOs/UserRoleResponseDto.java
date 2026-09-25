package com.eventbook.EventHub.domain.DTOs;

import com.eventbook.EventHub.domain.entity.Role;

import java.util.UUID;

public record UserRoleResponseDto(UUID id, String name, String email, Role role) {
}
