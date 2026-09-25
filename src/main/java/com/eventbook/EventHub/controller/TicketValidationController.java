package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.domain.DTOs.TicketValidationRequestDto;
import com.eventbook.EventHub.domain.DTOs.TicketValidationResponseDto;
import com.eventbook.EventHub.domain.entity.TicketValidation;
import com.eventbook.EventHub.domain.entity.TicketValidationMethod;
import com.eventbook.EventHub.mappers.TicketValidationMapper;
import com.eventbook.EventHub.services.TicketValidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

import static com.eventbook.EventHub.util.JwtUtil.parseUserId;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/ticket-validations")
@RequiredArgsConstructor
public class TicketValidationController {

    private final TicketValidationService ticketValidationService;
    private final TicketValidationMapper ticketValidationMapper;

    @PostMapping
    public ResponseEntity<TicketValidationResponseDto> validateTicket(
            @AuthenticationPrincipal Jwt jwt,
            Authentication authentication,
            @Valid @RequestBody TicketValidationRequestDto ticketValidationRequestDto
    ){
        UUID validatorId = parseUserId(jwt);
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN"));
        TicketValidationMethod method = ticketValidationRequestDto.getMethod();
        TicketValidation ticketValidation;
        if(TicketValidationMethod.MANUAL.equals(method)) {

            ticketValidation = ticketValidationService.validateTicketByManually(
                    ticketValidationRequestDto.getId()
                    , validatorId, admin
            );
        }
            else{
                ticketValidation = ticketValidationService.validateTicketByQrCode(
                    ticketValidationRequestDto.getId()
                    , validatorId, admin
                );
            }

            return ResponseEntity.ok(ticketValidationMapper.toTicketValidationResponseDto(ticketValidation));
        }

    }


