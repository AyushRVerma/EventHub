package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.exceptions.IdempotencyConflictException;
import com.eventbook.EventHub.exceptions.OrganizerCannotPurchaseTicketException;
import com.eventbook.EventHub.exceptions.TicketSoldOutException;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.repositories.TicketTypeRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
class ConcurrentTicketReservationIntegrationTest {
    private static final int INVENTORY = 100;
    private static final int CONCURRENT_BUYERS = 250;

    @Autowired TicketReservationService reservationService;
    @Autowired TicketReservationRepository reservationRepository;
    @Autowired TicketTypeRepository ticketTypeRepository;
    @Autowired UserRepository userRepository;
    @Autowired EventRepository eventRepository;

    @Test
    void twoHundredFiftyConcurrentPurchaseAttemptsNeverOversellOneHundredTickets() throws Exception {
        List<User> buyers = createUsers(CONCURRENT_BUYERS);
        User organizer = createUser("organizer@example.com");
        Event event = Event.builder()
                .name("Flash Sale")
                .venue("Online")
                .status(EventStatusEnum.PUBLISHED)
                .salesStart(LocalDateTime.now().minusMinutes(1))
                .salesEnd(LocalDateTime.now().plusHours(1))
                .organizer(organizer)
                .build();
        event = eventRepository.save(event);
        TicketType ticketType = TicketType.builder()
                .name("General")
                .price(500.0)
                .totalAvailable(INVENTORY)
                .availableQuantity(INVENTORY)
                .event(event)
                .build();
        ticketType = ticketTypeRepository.save(ticketType);

        UUID eventId = event.getId();
        UUID ticketTypeId = ticketType.getId();
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger reserved = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        List<Future<?>> attempts = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < CONCURRENT_BUYERS; i++) {
                User buyer = buyers.get(i);
                attempts.add(executor.submit(() -> {
                    start.await();
                    try {
                        reservationService.reserve(
                                buyer.getId(), ticketTypeId, eventId, "purchase-" + buyer.getId());
                        reserved.incrementAndGet();
                    } catch (TicketSoldOutException expected) {
                        soldOut.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> attempt : attempts) {
                attempt.get();
            }
        }

        TicketType afterSale = ticketTypeRepository.findById(ticketTypeId).orElseThrow();
        assertEquals(INVENTORY, reserved.get());
        assertEquals(CONCURRENT_BUYERS - INVENTORY, soldOut.get());
        assertEquals(0, afterSale.getAvailableQuantity());
        assertEquals(INVENTORY, reservationRepository.countByTicketTypeId(ticketTypeId));
    }

    @Test
    void oneThousandBuyersCompetingForLastSeatCreateExactlyOneReservation() throws Exception {
        int buyerCount = 1_000;
        List<User> buyers = createUsers(buyerCount);
        User organizer = createUser("last-seat-organizer-" + UUID.randomUUID() + "@example.com");
        Event event = eventRepository.save(Event.builder()
                .name("Last Seat")
                .venue("Online")
                .status(EventStatusEnum.PUBLISHED)
                .salesStart(LocalDateTime.now().minusMinutes(1))
                .salesEnd(LocalDateTime.now().plusHours(1))
                .organizer(organizer)
                .build());
        TicketType type = ticketTypeRepository.save(TicketType.builder()
                .name("General")
                .price(500.0)
                .totalAvailable(1)
                .availableQuantity(1)
                .event(event)
                .build());

        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger reserved = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();
        List<Future<?>> attempts = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (User buyer : buyers) {
                attempts.add(executor.submit(() -> {
                    start.await();
                    try {
                        reservationService.reserve(
                                buyer.getId(), type.getId(), event.getId(), "purchase-" + buyer.getId());
                        reserved.incrementAndGet();
                    } catch (TicketSoldOutException expected) {
                        soldOut.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> attempt : attempts) {
                attempt.get();
            }
        }

        assertEquals(1, reserved.get());
        assertEquals(buyerCount - 1, soldOut.get());
        assertEquals(0, ticketTypeRepository.findById(type.getId()).orElseThrow().getAvailableQuantity());
        assertEquals(1, reservationRepository.countByTicketTypeId(type.getId()));
    }

    @Test
    void concurrentRetriesWithOneIdempotencyKeyCreateOneReservation() throws Exception {
        User buyer = createUser("retry-" + UUID.randomUUID() + "@example.com");
        User organizer = createUser("retry-organizer-" + UUID.randomUUID() + "@example.com");
        Event event = Event.builder()
                .name("Idempotency Test")
                .venue("Online")
                .status(EventStatusEnum.PUBLISHED)
                .salesStart(LocalDateTime.now().minusMinutes(1))
                .salesEnd(LocalDateTime.now().plusHours(1))
                .organizer(organizer)
                .build();
        event = eventRepository.save(event);
        TicketType type = ticketTypeRepository.save(TicketType.builder()
                .name("General")
                .price(250.0)
                .totalAvailable(1)
                .availableQuantity(1)
                .event(event)
                .build());

        UUID eventId = event.getId();
        UUID typeId = type.getId();
        CountDownLatch start = new CountDownLatch(1);
        List<Future<UUID>> attempts = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 20; i++) {
                attempts.add(executor.submit(() -> {
                    start.await();
                    try {
                        return reservationService.reserve(buyer.getId(), typeId, eventId, "same-checkout");
                    } catch (DataIntegrityViolationException duplicate) {
                        return reservationService.findExisting(
                                buyer.getId(), typeId, eventId, "same-checkout");
                    }
                }));
            }
            start.countDown();
            UUID first = attempts.getFirst().get();
            for (Future<UUID> attempt : attempts) {
                assertEquals(first, attempt.get());
            }
        }

        assertEquals(1, reservationRepository.countByTicketTypeId(typeId));
        assertEquals(0, ticketTypeRepository.findById(typeId).orElseThrow().getAvailableQuantity());
        assertThrows(IdempotencyConflictException.class,
                () -> reservationService.findExisting(
                        buyer.getId(), UUID.randomUUID(), eventId, "same-checkout"));
    }

    @Test
    void organizerCannotReserveOwnEventEvenWhenCallingServiceDirectly() {
        User organizer = createUser("self-purchase-" + UUID.randomUUID() + "@example.com");
        Event event = eventRepository.save(Event.builder()
                .name("Own Event")
                .venue("Online")
                .status(EventStatusEnum.PUBLISHED)
                .salesStart(LocalDateTime.now().minusMinutes(1))
                .salesEnd(LocalDateTime.now().plusHours(1))
                .organizer(organizer)
                .build());
        TicketType type = ticketTypeRepository.save(TicketType.builder()
                .name("General")
                .price(250.0)
                .totalAvailable(1)
                .availableQuantity(1)
                .event(event)
                .build());

        assertThrows(OrganizerCannotPurchaseTicketException.class,
                () -> reservationService.reserve(
                        organizer.getId(), type.getId(), event.getId(), "self-purchase"));
        assertEquals(1, ticketTypeRepository.findById(type.getId()).orElseThrow().getAvailableQuantity());
        assertEquals(0, reservationRepository.countByTicketTypeId(type.getId()));
    }

    private List<User> createUsers(int count) {
        List<User> users = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            User user = new User();
            user.setId(UUID.randomUUID());
            user.setName("Buyer " + i);
            user.setEmail("buyer-" + UUID.randomUUID() + "@example.com");
            user.setRole(Role.ROLE_ATTENDEE);
            user.setAuthProvider(AuthProvider.KEYCLOAK);
            users.add(user);
        }
        return userRepository.saveAll(users);
    }

    private User createUser(String email) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setName("Organizer");
        user.setEmail(email);
        user.setRole(Role.ROLE_ORGANIZER);
        user.setAuthProvider(AuthProvider.KEYCLOAK);
        return userRepository.save(user);
    }
}
