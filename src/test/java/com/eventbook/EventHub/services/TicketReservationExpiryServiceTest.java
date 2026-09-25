package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.services.impl.OutboxService;
import com.eventbook.EventHub.services.impl.TicketReservationExpiryService;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketReservationExpiryServiceTest {
    @Mock TicketReservationRepository reservationRepository;
    @Mock TicketReservationService reservationService;
    @Mock OutboxService outboxService;
    @InjectMocks TicketReservationExpiryService service;

    @Test
    void expiresOldPendingReservationsAndReleasesInventory() {
        UUID ticketId = UUID.randomUUID();
        UUID ticketTypeId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PENDING_PAYMENT)
                .ticketType(TicketType.builder().id(ticketTypeId).build()).build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(ticket.getTicketType());
        reservation.setStatus(TicketReservationStatus.PENDING_PAYMENT);
        reservation.setInventoryHeld(true);
        when(reservationRepository.findExpiredForUpdate(
                eq(TicketReservationStatus.PENDING_PAYMENT), any(), any())).thenReturn(List.of(reservation));

        service.expireAbandonedReservations();

        assertEquals(TicketStatusEnum.EXPIRED, ticket.getStatus());
        assertEquals(TicketReservationStatus.EXPIRED, reservation.getStatus());
        verify(reservationService).releaseInventory(reservation);
        verify(outboxService).enqueueTicketReleased(ticketId, ticketTypeId);
    }
}
