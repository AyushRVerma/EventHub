package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketStatusEnum;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.TicketValidation;
import com.eventbook.EventHub.domain.entity.TicketValidationStatusEnum;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.repositories.QrCodeRepository;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketValidationRespository;
import com.eventbook.EventHub.services.impl.TicketValidationImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.springframework.security.access.AccessDeniedException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketValidationImplTest {

    @Mock
    private QrCodeRepository qrCodeRepository;
    @Mock
    private TicketValidationRespository ticketValidationRepository;
    @Mock
    private TicketRepository ticketRepository;

    @InjectMocks
    private TicketValidationImpl service;

    @Test
    void firstValidationOfPurchasedTicketIsValid() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED).build();
        when(ticketRepository.findByIdWithLock(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketValidationRepository.existsByTicketIdAndStatus(
                ticketId, TicketValidationStatusEnum.VALID)).thenReturn(false);
        when(ticketValidationRepository.save(any(TicketValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TicketValidation result = service.validateTicketByManually(ticketId, UUID.randomUUID(), true);

        assertEquals(TicketValidationStatusEnum.VALID, result.getStatus());
    }

    @Test
    void repeatedValidationIsInvalid() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED).build();
        when(ticketRepository.findByIdWithLock(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketValidationRepository.existsByTicketIdAndStatus(
                ticketId, TicketValidationStatusEnum.VALID)).thenReturn(true);
        when(ticketValidationRepository.save(any(TicketValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TicketValidation result = service.validateTicketByManually(ticketId, UUID.randomUUID(), true);

        assertEquals(TicketValidationStatusEnum.INVALID, result.getStatus());
    }

    @Test
    void pendingPaymentTicketIsInvalid() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PENDING_PAYMENT).build();
        when(ticketRepository.findByIdWithLock(ticketId)).thenReturn(Optional.of(ticket));
        when(ticketValidationRepository.existsByTicketIdAndStatus(
                ticketId, TicketValidationStatusEnum.VALID)).thenReturn(false);
        when(ticketValidationRepository.save(any(TicketValidation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        TicketValidation result = service.validateTicketByManually(ticketId, UUID.randomUUID(), true);

        assertEquals(TicketValidationStatusEnum.INVALID, result.getStatus());
    }

    @Test
    void validatorCannotValidateTicketForUnassignedEvent() {
        UUID ticketId = UUID.randomUUID();
        User organizer = new User();
        organizer.setId(UUID.randomUUID());
        Event event = Event.builder().organizer(organizer).build();
        TicketType ticketType = TicketType.builder().event(event).build();
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PURCHASED)
                .ticketType(ticketType).build();
        when(ticketRepository.findByIdWithLock(ticketId)).thenReturn(Optional.of(ticket));

        assertThrows(AccessDeniedException.class,
                () -> service.validateTicketByManually(ticketId, UUID.randomUUID(), false));
    }
}
