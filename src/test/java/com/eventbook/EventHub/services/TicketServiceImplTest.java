package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.repositories.TicketValidationRespository;
import com.eventbook.EventHub.services.impl.OutboxService;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import com.eventbook.EventHub.services.impl.TicketServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplTest {
    @Mock TicketRepository ticketRepository;
    @Mock TicketReservationRepository reservationRepository;
    @Mock TicketValidationRespository ticketValidationRepository;
    @Mock TicketReservationService reservationService;
    @Mock OutboxService outboxService;
    @Mock RazorpayService razorpayService;
    @InjectMocks TicketServiceImpl service;

    @Test
    void purchasedTicketWaitsForRefundWebhookBeforeReleasingInventory() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Event event = Event.builder().start(LocalDateTime.now().plusDays(2)).build();
        TicketType ticketType = TicketType.builder().event(event).build();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED)
                .ticketType(ticketType).razorpayPaymentId("pay_123").build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(ticketType);
        reservation.setStatus(TicketReservationStatus.CONFIRMED);
        when(reservationRepository.findByTicketIdAndPurchaserIdWithLock(ticketId, userId))
                .thenReturn(Optional.of(reservation));
        when(ticketValidationRepository.existsByTicketIdAndStatus(ticketId, TicketValidationStatusEnum.VALID))
                .thenReturn(false);
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        var response = service.cancelTicket(userId, ticketId);

        assertEquals(TicketStatusEnum.REFUND_PENDING, response.getStatus());
        assertEquals(TicketReservationStatus.REFUND_PENDING, reservation.getStatus());
        verify(razorpayService).refundPayment("pay_123");
        verify(reservationService, never()).releaseInventory(any());
        verify(outboxService, never()).enqueueTicketReleased(any(), any());
    }

    @Test
    void rejectsCancellationWhenTicketAlreadyScannedValid() {
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Event event = Event.builder().start(LocalDateTime.now().plusDays(2)).build();
        TicketType ticketType = TicketType.builder().event(event).build();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED)
                .ticketType(ticketType).razorpayPaymentId("pay_123").build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(ticketType);
        when(reservationRepository.findByTicketIdAndPurchaserIdWithLock(ticketId, userId))
                .thenReturn(Optional.of(reservation));
        when(ticketValidationRepository.existsByTicketIdAndStatus(ticketId, TicketValidationStatusEnum.VALID))
                .thenReturn(true);

        assertThrows(IllegalStateException.class, () -> service.cancelTicket(userId, ticketId));
        verifyNoInteractions(razorpayService);
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void rejectsCancellationAfterEventHasStarted() {
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Event event = Event.builder().start(LocalDateTime.now().minusMinutes(5)).build();
        TicketType ticketType = TicketType.builder().event(event).build();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED)
                .ticketType(ticketType).razorpayPaymentId("pay_123").build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(ticketType);
        when(reservationRepository.findByTicketIdAndPurchaserIdWithLock(ticketId, userId))
                .thenReturn(Optional.of(reservation));
        when(ticketValidationRepository.existsByTicketIdAndStatus(ticketId, TicketValidationStatusEnum.VALID))
                .thenReturn(false);

        assertThrows(IllegalStateException.class, () -> service.cancelTicket(userId, ticketId));
        verifyNoInteractions(razorpayService);
        verify(ticketRepository, never()).save(any());
    }
}
