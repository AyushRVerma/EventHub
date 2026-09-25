package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.services.impl.OutboxService;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import com.eventbook.EventHub.services.impl.TicketServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplTest {
    @Mock TicketRepository ticketRepository;
    @Mock TicketReservationRepository reservationRepository;
    @Mock TicketReservationService reservationService;
    @Mock OutboxService outboxService;
    @Mock RazorpayService razorpayService;
    @InjectMocks TicketServiceImpl service;

    @Test
    void purchasedTicketWaitsForRefundWebhookBeforeReleasingInventory() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED)
                .razorpayPaymentId("pay_123").build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setStatus(TicketReservationStatus.CONFIRMED);
        when(reservationRepository.findByTicketIdAndPurchaserIdWithLock(ticketId, userId))
                .thenReturn(Optional.of(reservation));
        when(ticketRepository.save(ticket)).thenReturn(ticket);

        var response = service.cancelTicket(userId, ticketId);

        assertEquals(TicketStatusEnum.REFUND_PENDING, response.getStatus());
        assertEquals(TicketReservationStatus.REFUND_PENDING, reservation.getStatus());
        verify(razorpayService).refundPayment("pay_123");
        verify(reservationService, never()).releaseInventory(any());
        verify(outboxService, never()).enqueueTicketReleased(any(), any());
    }
}
