package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.domain.entity.Role;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.domain.models.UpdateEventRequest;
import com.eventbook.EventHub.domain.models.UpdateTicketTypeRequest;
import com.eventbook.EventHub.exceptions.EventUpdateException;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.repositories.TicketTypeRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.services.impl.EventServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
class EventCapacityUpdateIntegrationTest {

    @TestConfiguration
    static class TestCacheConfiguration {
        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new NoOpCacheManager();
        }
    }

    @Autowired EventServiceImpl eventService;
    @Autowired EventRepository eventRepository;
    @Autowired TicketTypeRepository ticketTypeRepository;
    @Autowired UserRepository userRepository;

    @Test
    void decreasingCapacityWithoutReservationsUpdatesTotalAndAvailableSeats() {
        TicketType ticketType = createTicketType(100, 100);

        eventService.updateEventForOrganizer(
                ticketType.getEvent().getOrganizer().getId(),
                ticketType.getEvent().getId(),
                updateRequest(ticketType, 25));

        TicketType updated = ticketTypeRepository.findById(ticketType.getId()).orElseThrow();
        assertEquals(25, updated.getTotalAvailable());
        assertEquals(25, updated.getAvailableQuantity());
    }

    @Test
    void decreasingCapacityPreservesSeatsAlreadyHeld() {
        TicketType ticketType = createTicketType(100, 90);

        eventService.updateEventForOrganizer(
                ticketType.getEvent().getOrganizer().getId(),
                ticketType.getEvent().getId(),
                updateRequest(ticketType, 25));

        TicketType updated = ticketTypeRepository.findById(ticketType.getId()).orElseThrow();
        assertEquals(25, updated.getTotalAvailable());
        assertEquals(15, updated.getAvailableQuantity());
    }

    @Test
    void capacityCannotDropBelowSeatsAlreadyHeld() {
        TicketType ticketType = createTicketType(100, 90);

        assertThrows(EventUpdateException.class, () -> eventService.updateEventForOrganizer(
                ticketType.getEvent().getOrganizer().getId(),
                ticketType.getEvent().getId(),
                updateRequest(ticketType, 9)));

        TicketType unchanged = ticketTypeRepository.findById(ticketType.getId()).orElseThrow();
        assertEquals(100, unchanged.getTotalAvailable());
        assertEquals(90, unchanged.getAvailableQuantity());
    }

    private TicketType createTicketType(int total, int available) {
        User organizer = new User();
        organizer.setId(UUID.randomUUID());
        organizer.setName("Organizer");
        organizer.setEmail("organizer-" + UUID.randomUUID() + "@example.com");
        organizer.setRole(Role.ROLE_ORGANIZER);
        userRepository.save(organizer);

        Event event = Event.builder()
                .name("Capacity Test")
                .venue("Test Venue")
                .status(EventStatusEnum.PUBLISHED)
                .start(LocalDateTime.now().plusDays(30))
                .end(LocalDateTime.now().plusDays(30).plusHours(2))
                .salesStart(LocalDateTime.now().minusDays(1))
                .salesEnd(LocalDateTime.now().plusDays(29))
                .organizer(organizer)
                .build();
        eventRepository.save(event);

        TicketType ticketType = TicketType.builder()
                .name("General Admission")
                .price(499.0)
                .totalAvailable(total)
                .availableQuantity(available)
                .event(event)
                .build();
        return ticketTypeRepository.save(ticketType);
    }

    private UpdateEventRequest updateRequest(TicketType ticketType, int newCapacity) {
        Event event = ticketType.getEvent();
        return new UpdateEventRequest(
                event.getId(), event.getName(), event.getStart(), event.getEnd(),
                event.getVenue(), event.getSalesStart(), event.getSalesEnd(), event.getStatus(),
                List.of(new UpdateTicketTypeRequest(
                        ticketType.getId(), ticketType.getName(), ticketType.getPrice(),
                        ticketType.getDescription(), newCapacity)));
    }
}
