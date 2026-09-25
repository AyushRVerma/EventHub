package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.DTOs.CreateRazorpayOrderResponseDto;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import com.eventbook.EventHub.services.impl.TicketTypeServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketTypeServiceImplTest {
    @Mock TicketReservationService reservationService;
    @InjectMocks TicketTypeServiceImpl service;

    @Test
    void idempotencyKeyIsRequired() {
        assertThrows(IllegalArgumentException.class,
                () -> service.purchaseTicket(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), " "));
        verifyNoInteractions(reservationService);
    }

    @Test
    void repeatedRequestReturnsTheExistingPaymentOrder() {
        UUID userId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID reservationId = UUID.randomUUID();
        CreateRazorpayOrderResponseDto expected = CreateRazorpayOrderResponseDto.builder()
                .ticketId(UUID.randomUUID()).orderId("order_123").build();

        when(reservationService.reserve(userId, typeId, eventId, "purchase-1"))
                .thenThrow(new DataIntegrityViolationException("duplicate"));
        when(reservationService.findExisting(userId, typeId, eventId, "purchase-1"))
                .thenReturn(reservationId);
        when(reservationService.ensurePaymentOrder(reservationId)).thenReturn(expected);

        assertEquals(expected, service.purchaseTicket(userId, typeId, eventId, " purchase-1 "));
        verify(reservationService).ensurePaymentOrder(reservationId);
    }
}
