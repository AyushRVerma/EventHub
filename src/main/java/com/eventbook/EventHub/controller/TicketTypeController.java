package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.services.TicketTypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static com.eventbook.EventHub.util.JwtUtil.parseUserId;

import com.eventbook.EventHub.domain.DTOs.CreateRazorpayOrderResponseDto;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/events/{eventId}/ticket-types")
public class TicketTypeController {

    private final TicketTypeService ticketTypeService;

    @PostMapping("/{ticketTypeId}/tickets")
    public ResponseEntity<CreateRazorpayOrderResponseDto> purchaseTicket(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ticketTypeId,
            @PathVariable UUID eventId,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {

        CreateRazorpayOrderResponseDto responseDto = ticketTypeService.purchaseTicket(
                parseUserId(jwt), ticketTypeId, eventId, idempotencyKey);
        return new ResponseEntity<>(responseDto, HttpStatus.CREATED);
    }
}
