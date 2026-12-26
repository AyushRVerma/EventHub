package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.domain.DTOs.RazorpayVerifyRequestDto;
import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.services.impl.RazorpayWebhookService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static com.eventbook.EventHub.util.JwtUtil.parseUserId;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentVerificationController {

    private final RazorpayWebhookService webhookService;

    @PostMapping("/verify")
    @PreAuthorize("hasRole('ATTENDEE')")
    public ResponseEntity<Map<String, String>> verifyCheckoutPayment(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RazorpayVerifyRequestDto request) {
        Ticket ticket = webhookService.verifyAndConfirmCheckoutPayment(
                parseUserId(jwt),
                request.getRazorpayOrderId(),
                request.getRazorpayPaymentId(),
                request.getRazorpaySignature()
        );
        return ResponseEntity.ok(Map.of(
                "ticketId", ticket.getId().toString(),
                "status", ticket.getStatus().name()
        ));
    }
}
