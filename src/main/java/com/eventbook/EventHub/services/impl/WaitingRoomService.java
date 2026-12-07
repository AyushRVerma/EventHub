package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.DTOs.WaitingRoomStatusDto;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.exceptions.EventNotFoundException;
import com.eventbook.EventHub.repositories.EventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Redis-backed virtual waiting room that admits attendees in steady batches
 * so flash-sale crowds do not overwhelm PostgreSQL and Razorpay at once.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WaitingRoomService {

    private static final String ACTIVE_EVENTS_KEY = "waiting_room:active_events";
    private static final String QUEUE_KEY_PREFIX = "waiting_room:queue:";
    private static final String SEQ_KEY_PREFIX = "waiting_room:seq:";
    private static final String PASS_KEY_PREFIX = "waiting_room:pass:";

    private static final DefaultRedisScript<Long> JOIN_QUEUE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[2]) == 1 then
                return -1
            end
            if not redis.call('ZSCORE', KEYS[1], ARGV[1]) then
                local seq = redis.call('INCR', KEYS[4])
                redis.call('ZADD', KEYS[1], seq, ARGV[1])
            end
            redis.call('SADD', KEYS[3], ARGV[2])
            return redis.call('ZRANK', KEYS[1], ARGV[1])
            """, Long.class);

    private static final DefaultRedisScript<Long> ADMIT_BATCH_SCRIPT = new DefaultRedisScript<>("""
            local popped = redis.call('ZPOPMIN', KEYS[1], tonumber(ARGV[1]))
            local admitted = 0
            for i = 1, #popped, 2 do
                local userId = popped[i]
                local passKey = ARGV[2] .. userId
                redis.call('SET', passKey, 'ADMITTED', 'EX', tonumber(ARGV[3]))
                admitted = admitted + 1
            end
            if redis.call('ZCARD', KEYS[1]) == 0 then
                redis.call('SREM', KEYS[2], ARGV[4])
            end
            return admitted
            """, Long.class);

    private final RedisTemplate<String, String> redisTemplate;
    private final EventRepository eventRepository;

    @Value("${app.waiting-room.enabled:true}")
    private boolean enabled;

    @Value("${app.waiting-room.require-pass:true}")
    private boolean requirePass;

    @Value("${app.waiting-room.batch-size:200}")
    private int batchSize;

    @Value("${app.waiting-room.pass-ttl-seconds:300}")
    private long passTtlSeconds;

    public WaitingRoomStatusDto joinQueue(UUID eventId, UUID userId) {
        eventRepository.findByIdAndStatus(eventId, EventStatusEnum.PUBLISHED)
                .orElseThrow(() -> new EventNotFoundException("Published event with id %s not found".formatted(eventId)));

        if (!enabled) {
            return WaitingRoomStatusDto.builder()
                    .eventId(eventId)
                    .status("ADMITTED")
                    .position(0L)
                    .totalWaiting(0L)
                    .passRemainingSeconds(passTtlSeconds)
                    .message("Waiting room is disabled; you can proceed to checkout.")
                    .build();
        }

        try {
            String queueKey = queueKey(eventId);
            String passKey = passKey(eventId, userId);
            Long rank = redisTemplate.execute(
                    JOIN_QUEUE_SCRIPT,
                    List.of(queueKey, passKey, ACTIVE_EVENTS_KEY, seqKey(eventId)),
                    userId.toString(),
                    eventId.toString()
            );

            if (rank != null && rank == -1L) {
                return admittedStatus(eventId, passKey);
            }

            Long total = redisTemplate.opsForZSet().zCard(queueKey);
            long position = rank != null ? rank + 1 : 1L;
            return WaitingRoomStatusDto.builder()
                    .eventId(eventId)
                    .status("WAITING")
                    .position(position)
                    .totalWaiting(total != null ? total : position)
                    .message("You are #" + position + " in the waiting room.")
                    .build();
        } catch (DataAccessException ex) {
            log.warn("Redis waiting room unavailable during join for event {}; admitting directly", eventId, ex);
            return WaitingRoomStatusDto.builder()
                    .eventId(eventId)
                    .status("ADMITTED")
                    .position(0L)
                    .totalWaiting(0L)
                    .passRemainingSeconds(passTtlSeconds)
                    .message("Waiting room unavailable; you may proceed directly.")
                    .build();
        }
    }

    public WaitingRoomStatusDto getStatus(UUID eventId, UUID userId) {
        if (!enabled) {
            return WaitingRoomStatusDto.builder()
                    .eventId(eventId)
                    .status("ADMITTED")
                    .position(0L)
                    .totalWaiting(0L)
                    .passRemainingSeconds(passTtlSeconds)
                    .message("Waiting room is disabled; you can proceed to checkout.")
                    .build();
        }

        try {
            String passKey = passKey(eventId, userId);
            if (Boolean.TRUE.equals(redisTemplate.hasKey(passKey))) {
                return admittedStatus(eventId, passKey);
            }

            String queueKey = queueKey(eventId);
            Long rank = redisTemplate.opsForZSet().rank(queueKey, userId.toString());
            Long total = redisTemplate.opsForZSet().zCard(queueKey);
            if (rank != null) {
                long position = rank + 1;
                return WaitingRoomStatusDto.builder()
                        .eventId(eventId)
                        .status("WAITING")
                        .position(position)
                        .totalWaiting(total != null ? total : position)
                        .message("You are #" + position + " in the waiting room.")
                        .build();
            }

            return WaitingRoomStatusDto.builder()
                    .eventId(eventId)
                    .status("NOT_IN_QUEUE")
                    .totalWaiting(total != null ? total : 0L)
                    .message("You have not joined the waiting room for this event.")
                    .build();
        } catch (DataAccessException ex) {
            log.warn("Redis waiting room unavailable during status check for event {}", eventId, ex);
            return WaitingRoomStatusDto.builder()
                    .eventId(eventId)
                    .status("ADMITTED")
                    .position(0L)
                    .totalWaiting(0L)
                    .message("Waiting room unavailable; you may proceed directly.")
                    .build();
        }
    }

    public boolean hasValidCheckoutPass(UUID eventId, UUID userId) {
        if (!enabled || !requirePass) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(passKey(eventId, userId)));
        } catch (DataAccessException ex) {
            log.warn("Redis waiting room unavailable during pass check for event {}; allowing fallback", eventId, ex);
            return true;
        }
    }

    @Scheduled(fixedDelayString = "${app.waiting-room.admit-delay-ms:5000}")
    @SchedulerLock(name = "waiting_room_admit_batches", lockAtMostFor = "30s", lockAtLeastFor = "2s")
    public void admitScheduledBatches() {
        if (!enabled) {
            return;
        }
        try {
            Set<String> activeEvents = redisTemplate.opsForSet().members(ACTIVE_EVENTS_KEY);
            if (activeEvents == null || activeEvents.isEmpty()) {
                return;
            }
            for (String eventIdStr : activeEvents) {
                UUID eventId = UUID.fromString(eventIdStr);
                Long admitted = admitBatchForEvent(eventId);
                if (admitted != null && admitted > 0) {
                    log.info("Admitted {} waiting users into checkout for event {}", admitted, eventId);
                }
            }
        } catch (DataAccessException ex) {
            log.warn("Failed to run waiting room batch admission", ex);
        }
    }

    public Long admitBatchForEvent(UUID eventId) {
        return redisTemplate.execute(
                ADMIT_BATCH_SCRIPT,
                List.of(queueKey(eventId), ACTIVE_EVENTS_KEY),
                String.valueOf(batchSize),
                PASS_KEY_PREFIX + eventId + ":",
                String.valueOf(passTtlSeconds),
                eventId.toString()
        );
    }

    private WaitingRoomStatusDto admittedStatus(UUID eventId, String passKey) {
        Long ttl = redisTemplate.getExpire(passKey, TimeUnit.SECONDS);
        long remaining = ttl != null && ttl > 0 ? ttl : passTtlSeconds;
        return WaitingRoomStatusDto.builder()
                .eventId(eventId)
                .status("ADMITTED")
                .position(0L)
                .totalWaiting(0L)
                .passRemainingSeconds(remaining)
                .message("It is your turn! You have " + remaining + " seconds to complete checkout.")
                .build();
    }

    private String queueKey(UUID eventId) {
        return QUEUE_KEY_PREFIX + eventId;
    }

    private String seqKey(UUID eventId) {
        return SEQ_KEY_PREFIX + eventId;
    }

    private String passKey(UUID eventId, UUID userId) {
        return PASS_KEY_PREFIX + eventId + ":" + userId;
    }
}
