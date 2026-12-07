package com.eventbook.EventHub.services.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;

/**
 * Fast Redis inventory gatekeeper for flash ticket sales.
 * Blocks sold-out requests in memory before they compete for a PostgreSQL row lock.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RedisInventoryGateService {

    public enum AcquireResult {
        ACQUIRED,
        SOLD_OUT,
        NOT_INITIALIZED,
        BYPASSED
    }

    private static final String KEY_PREFIX = "ticket_stock:";
    private static final long TTL_SECONDS = Duration.ofHours(24).toSeconds();

    private static final DefaultRedisScript<Long> TRY_ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            if not current then
                return -1
            end
            local qty = tonumber(current)
            if qty == nil or qty <= 0 then
                return 0
            end
            redis.call('DECR', KEYS[1])
            redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
            return 1
            """, Long.class);

    private static final DefaultRedisScript<Long> RELEASE_IF_PRESENT_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('GET', KEYS[1])
            if not current then
                return 0
            end
            local qty = tonumber(current)
            local maxQty = tonumber(ARGV[1])
            if qty ~= nil and qty < maxQty then
                redis.call('INCR', KEYS[1])
            end
            redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2]))
            return 1
            """, Long.class);

    private final RedisTemplate<String, String> redisTemplate;

    @Value("${app.redis-inventory-gate.enabled:true}")
    private boolean enabled;

    public AcquireResult tryAcquireSeat(UUID ticketTypeId) {
        if (!enabled) {
            return AcquireResult.BYPASSED;
        }
        try {
            Long result = redisTemplate.execute(
                    TRY_ACQUIRE_SCRIPT,
                    Collections.singletonList(stockKey(ticketTypeId)),
                    String.valueOf(TTL_SECONDS)
            );
            if (result == null) {
                return AcquireResult.BYPASSED;
            }
            if (result == 1L) {
                return AcquireResult.ACQUIRED;
            }
            if (result == 0L) {
                return AcquireResult.SOLD_OUT;
            }
            return AcquireResult.NOT_INITIALIZED;
        } catch (DataAccessException ex) {
            log.warn("Redis inventory gate unavailable for ticketType {}; falling back to PostgreSQL", ticketTypeId, ex);
            return AcquireResult.BYPASSED;
        }
    }

    public void seedIfAbsent(UUID ticketTypeId, int availableQuantity) {
        if (!enabled) {
            return;
        }
        try {
            redisTemplate.opsForValue().setIfAbsent(
                    stockKey(ticketTypeId),
                    String.valueOf(Math.max(0, availableQuantity)),
                    Duration.ofSeconds(TTL_SECONDS)
            );
        } catch (DataAccessException ex) {
            log.warn("Unable to seed Redis inventory for ticketType {}", ticketTypeId, ex);
        }
    }

    public void syncStock(UUID ticketTypeId, int availableQuantity) {
        if (!enabled) {
            return;
        }
        try {
            redisTemplate.opsForValue().set(
                    stockKey(ticketTypeId),
                    String.valueOf(Math.max(0, availableQuantity)),
                    Duration.ofSeconds(TTL_SECONDS)
            );
        } catch (DataAccessException ex) {
            log.warn("Unable to sync Redis inventory for ticketType {}", ticketTypeId, ex);
        }
    }

    public void releaseSeat(UUID ticketTypeId, int maxAvailable) {
        if (!enabled) {
            return;
        }
        try {
            redisTemplate.execute(
                    RELEASE_IF_PRESENT_SCRIPT,
                    Collections.singletonList(stockKey(ticketTypeId)),
                    String.valueOf(Math.max(0, maxAvailable)),
                    String.valueOf(TTL_SECONDS)
            );
        } catch (DataAccessException ex) {
            log.warn("Unable to release Redis seat for ticketType {}", ticketTypeId, ex);
        }
    }

    public void deleteStock(UUID ticketTypeId) {
        if (!enabled) {
            return;
        }
        try {
            redisTemplate.delete(stockKey(ticketTypeId));
        } catch (DataAccessException ex) {
            log.warn("Unable to delete Redis inventory key for ticketType {}", ticketTypeId, ex);
        }
    }

    private String stockKey(UUID ticketTypeId) {
        return KEY_PREFIX + ticketTypeId;
    }
}
