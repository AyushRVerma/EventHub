package com.eventbook.EventHub.repositories;

import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.domain.entity.Role;
import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketStatusEnum;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.TicketValidation;
import com.eventbook.EventHub.domain.entity.TicketValidationMethod;
import com.eventbook.EventHub.domain.entity.TicketValidationStatusEnum;
import com.eventbook.EventHub.domain.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class TicketRepositoryAnalyticsTest {

    @Autowired UserRepository userRepository;
    @Autowired EventRepository eventRepository;
    @Autowired TicketTypeRepository ticketTypeRepository;
    @Autowired TicketRepository ticketRepository;
    @Autowired TicketValidationRespository validationRepository;

    @Test
    void countsOnlyPurchasedTicketsWithAtLeastOneValidScan() {
        User organizer = new User();
        organizer.setId(UUID.randomUUID());
        organizer.setName("Analytics Organizer");
        organizer.setEmail("organizer-" + organizer.getId() + "@example.com");
        organizer.setRole(Role.ROLE_ORGANIZER);
        organizer = userRepository.save(organizer);

        Event event = Event.builder()
                .name("Analytics Event")
                .venue("Test Venue")
                .status(EventStatusEnum.PUBLISHED)
                .organizer(organizer)
                .build();
        eventRepository.save(event);

        TicketType type = TicketType.builder()
                .name("General")
                .price(100.0)
                .totalAvailable(10)
                .availableQuantity(10)
                .event(event)
                .build();
        ticketTypeRepository.save(type);

        addTicket(type, TicketStatusEnum.PURCHASED, TicketValidationStatusEnum.INVALID);
        addTicket(type, TicketStatusEnum.PURCHASED,
                TicketValidationStatusEnum.VALID, TicketValidationStatusEnum.INVALID);
        addTicket(type, TicketStatusEnum.PURCHASED,
                TicketValidationStatusEnum.VALID, TicketValidationStatusEnum.VALID);
        addTicket(type, TicketStatusEnum.PENDING_PAYMENT, TicketValidationStatusEnum.VALID);

        assertEquals(2L, ticketRepository.countValidatedTicketsForOrganizer(organizer.getId()));
    }

    private void addTicket(TicketType type, TicketStatusEnum status,
                           TicketValidationStatusEnum... validationStatuses) {
        Ticket ticket = new Ticket();
        ticket.setTicketType(type);
        ticket.setStatus(status);
        ticketRepository.save(ticket);

        for (TicketValidationStatusEnum validationStatus : validationStatuses) {
            TicketValidation validation = new TicketValidation();
            validation.setTicket(ticket);
            validation.setStatus(validationStatus);
            validation.setValidationMethod(TicketValidationMethod.MANUAL);
            validationRepository.save(validation);
        }
    }
}
