package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.DTOs.CreateRazorpayOrderResponseDto;
import com.eventbook.EventHub.services.TicketTypeService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketTypeServiceImpl implements TicketTypeService {
    private final TicketReservationService reservationService;

    @Override
    public CreateRazorpayOrderResponseDto purchaseTicket(
            UUID userId, UUID ticketTypeId, UUID eventId, String idempotencyKey) {
        String normalizedKey = normalizeIdempotencyKey(idempotencyKey);
        UUID reservationId;
        try {
            reservationId = reservationService.reserve(userId, ticketTypeId, eventId, normalizedKey);
        } catch (DataIntegrityViolationException duplicateRequest) {
            reservationId = reservationService.findExisting(
                    userId, ticketTypeId, eventId, normalizedKey);
        }
        return reservationService.ensurePaymentOrder(reservationId);
    }

    private String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required");
        }
        String normalized = idempotencyKey.trim();
        if (normalized.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key must be at most 128 characters");
        }
        return normalized;
    }
}
