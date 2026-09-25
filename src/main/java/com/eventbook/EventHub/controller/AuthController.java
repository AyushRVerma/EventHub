package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.domain.DTOs.RegisterRequestDto;
import com.eventbook.EventHub.domain.DTOs.UserRoleResponseDto;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.services.KeycloakAdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final KeycloakAdminService keycloakAdminService;

    @PostMapping("/register")
    public ResponseEntity<UserRoleResponseDto> registerUser(@Valid @RequestBody RegisterRequestDto request) {
        User registeredUser = keycloakAdminService.registerUser(request);
        return new ResponseEntity<>(new UserRoleResponseDto(
                registeredUser.getId(), registeredUser.getName(),
                registeredUser.getEmail(), registeredUser.getRole()), HttpStatus.CREATED);
    }
}
