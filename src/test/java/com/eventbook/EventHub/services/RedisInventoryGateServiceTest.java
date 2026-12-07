package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.domain.entity.TicketReservation;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.exceptions.OrganizerCannotPurchaseTicketException;
import com.eventbook.EventHub.exceptions.TicketSoldOutException;
import com.eventbook.EventHub.exceptions.WaitingRoomPassRequiredException;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.repositories.TicketTypeRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.services.impl.RedisInventoryGateService;
import com.eventbook.EventHub.services.impl.RedisInventoryGateService.AcquireResult;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import com.eventbook.EventHub.services.impl.WaitingRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisInventoryGateServiceTest {

    private RedisTemplate<String, String> redisTemplate;
    private ValueOperations<String, String> valueOps;
    private RedisInventoryGateService gateService;
    private final Map<String, Integer> fakeRedisStock = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(RedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);

        gateService = new RedisInventoryGateService(redisTemplate);
        ReflectionTestUtils.setField(gateService, "enabled", true);

        doAnswer(invocation -> {
            String key = invocation.getArgument(0);
            int qty = Integer.parseInt(invocation.getArgument(1));
            fakeRedisStock.putIfAbsent(key, qty);
            return true;
        }).when(valueOps).setIfAbsent(any(), any(), any(Duration.class));

        doAnswer(invocation -> {
            String key = invocation.getArgument(0);
            int qty = Integer.parseInt(invocation.getArgument(1));
            fakeRedisStock.put(key, qty);
            return null;
        }).when(valueOps).set(any(), any(), any(Duration.class));

        doAnswer(invocation -> {
            RedisScript<Long> script = invocation.getArgument(0);
            List<String> keys = invocation.getArgument(1);
            String key = keys.getFirst();
            String lua = script.getScriptAsString();

            if (lua.contains("DECR")) {
                Integer current = fakeRedisStock.get(key);
                if (current == null) {
                    return -1L;
                }
                if (current <= 0) {
                    return 0L;
                }
                fakeRedisStock.put(key, current - 1);
                return 1L;
            }

            Integer current = fakeRedisStock.get(key);
            if (current == null) {
                return 0L;
            }
            int maxQty = Integer.parseInt(invocation.getArgument(2));
            if (current < maxQty) {
                fakeRedisStock.put(key, current + 1);
            }
            return 1L;
        }).when(redisTemplate).execute(any(RedisScript.class), anyList(), any(Object[].class));
    }

    @Test
    void coldStartSeedsFromStockAndBlocksOnceSoldOut() {
        UUID typeId = UUID.randomUUID();

        assertEquals(AcquireResult.NOT_INITIALIZED, gateService.tryAcquireSeat(typeId));

        gateService.seedIfAbsent(typeId, 2);
        assertEquals(AcquireResult.ACQUIRED, gateService.tryAcquireSeat(typeId));
        assertEquals(AcquireResult.ACQUIRED, gateService.tryAcquireSeat(typeId));
        assertEquals(AcquireResult.SOLD_OUT, gateService.tryAcquireSeat(typeId));
        assertEquals(0, fakeRedisStock.get("ticket_stock:" + typeId));

        gateService.releaseSeat(typeId, 2);
        assertEquals(1, fakeRedisStock.get("ticket_stock:" + typeId));
        assertEquals(AcquireResult.ACQUIRED, gateService.tryAcquireSeat(typeId));
    }

    @Test
    void redisOutageFallsBackGracefullyToPostgres() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenThrow(new RedisConnectionFailureException("Redis down"));

        assertEquals(AcquireResult.BYPASSED, gateService.tryAcquireSeat(UUID.randomUUID()));
    }

    @Test
    void soldOutInRedisStopsBeforePostgresRowUpdate() {
        UserRepository userRepo = mock(UserRepository.class);
        TicketTypeRepository typeRepo = mock(TicketTypeRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketReservationRepository resRepo = mock(TicketReservationRepository.class);
        RazorpayService razorpay = mock(RazorpayService.class);
        WaitingRoomService waitingRoom = mock(WaitingRoomService.class);
        when(waitingRoom.hasValidCheckoutPass(any(), any())).thenReturn(true);

        TicketReservationService reservationService = new TicketReservationService(
                userRepo, typeRepo, ticketRepo, resRepo, razorpay, gateService, waitingRoom);

        UUID userId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        gateService.syncStock(typeId, 0);
        when(resRepo.findByPurchaserIdAndIdempotencyKey(userId, "key-1")).thenReturn(Optional.empty());

        assertThrows(TicketSoldOutException.class,
                () -> reservationService.reserve(userId, typeId, eventId, "key-1"));

        verify(typeRepo, never()).reserveOne(any());
        verify(userRepo, never()).findById(any());
    }

    @Test
    void failedValidationReleasesRedisSeatBackToStock() {
        UserRepository userRepo = mock(UserRepository.class);
        TicketTypeRepository typeRepo = mock(TicketTypeRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketReservationRepository resRepo = mock(TicketReservationRepository.class);
        RazorpayService razorpay = mock(RazorpayService.class);
        WaitingRoomService waitingRoom = mock(WaitingRoomService.class);
        when(waitingRoom.hasValidCheckoutPass(any(), any())).thenReturn(true);

        TicketReservationService reservationService = new TicketReservationService(
                userRepo, typeRepo, ticketRepo, resRepo, razorpay, gateService, waitingRoom);

        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();

        User organizer = new User();
        organizer.setId(organizerId);
        Event event = Event.builder()
                .id(eventId)
                .status(EventStatusEnum.PUBLISHED)
                .salesStart(LocalDateTime.now().minusMinutes(5))
                .salesEnd(LocalDateTime.now().plusHours(1))
                .organizer(organizer)
                .build();
        TicketType ticketType = TicketType.builder()
                .id(typeId)
                .totalAvailable(5)
                .availableQuantity(5)
                .event(event)
                .build();

        gateService.syncStock(typeId, 5);
        when(resRepo.findByPurchaserIdAndIdempotencyKey(organizerId, "key-2")).thenReturn(Optional.empty());
        when(userRepo.findById(organizerId)).thenReturn(Optional.of(organizer));
        when(typeRepo.findById(typeId)).thenReturn(Optional.of(ticketType));

        assertThrows(OrganizerCannotPurchaseTicketException.class,
                () -> reservationService.reserve(organizerId, typeId, eventId, "key-2"));

        assertEquals(5, fakeRedisStock.get("ticket_stock:" + typeId));
        verify(typeRepo, never()).reserveOne(any());
    }

    @Test
    void purchaseWithoutWaitingRoomPassIsRejectedBeforeTouchingStock() {
        UserRepository userRepo = mock(UserRepository.class);
        TicketTypeRepository typeRepo = mock(TicketTypeRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketReservationRepository resRepo = mock(TicketReservationRepository.class);
        RazorpayService razorpay = mock(RazorpayService.class);
        WaitingRoomService waitingRoom = mock(WaitingRoomService.class);

        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID typeId = UUID.randomUUID();
        gateService.syncStock(typeId, 5);
        when(resRepo.findByPurchaserIdAndIdempotencyKey(userId, "key-3")).thenReturn(Optional.empty());
        when(waitingRoom.hasValidCheckoutPass(eventId, userId)).thenReturn(false);

        TicketReservationService reservationService = new TicketReservationService(
                userRepo, typeRepo, ticketRepo, resRepo, razorpay, gateService, waitingRoom);

        assertThrows(WaitingRoomPassRequiredException.class,
                () -> reservationService.reserve(userId, typeId, eventId, "key-3"));

        assertEquals(5, fakeRedisStock.get("ticket_stock:" + typeId));
        verify(typeRepo, never()).reserveOne(any());
    }
}
