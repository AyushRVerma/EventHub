package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.DTOs.WaitingRoomStatusDto;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.services.impl.WaitingRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WaitingRoomServiceTest {

    private RedisTemplate<String, String> redisTemplate;
    private EventRepository eventRepository;
    private WaitingRoomService waitingRoomService;

    private final Map<String, Map<String, Double>> fakeZSets = new HashMap<>();
    private final Map<String, Set<String>> fakeSets = new HashMap<>();
    private final Map<String, String> fakePasses = new HashMap<>();
    private final Map<String, Long> fakeSeqs = new HashMap<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(RedisTemplate.class);
        eventRepository = mock(EventRepository.class);
        ZSetOperations<String, String> zSetOps = mock(ZSetOperations.class);
        SetOperations<String, String> setOps = mock(SetOperations.class);

        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        when(redisTemplate.opsForSet()).thenReturn(setOps);

        waitingRoomService = new WaitingRoomService(redisTemplate, eventRepository);
        ReflectionTestUtils.setField(waitingRoomService, "enabled", true);
        ReflectionTestUtils.setField(waitingRoomService, "requirePass", true);
        ReflectionTestUtils.setField(waitingRoomService, "batchSize", 2);
        ReflectionTestUtils.setField(waitingRoomService, "passTtlSeconds", 300L);

        when(redisTemplate.hasKey(any())).thenAnswer(inv -> fakePasses.containsKey(inv.getArgument(0)));
        when(redisTemplate.getExpire(any(), any(TimeUnit.class))).thenAnswer(inv ->
                fakePasses.containsKey(inv.getArgument(0)) ? 300L : -2L);

        when(zSetOps.zCard(any())).thenAnswer(inv ->
                (long) fakeZSets.getOrDefault(inv.getArgument(0), Map.of()).size());
        when(zSetOps.rank(any(), any())).thenAnswer(inv -> {
            Map<String, Double> map = fakeZSets.getOrDefault(inv.getArgument(0), Map.of());
            String member = inv.getArgument(1);
            if (!map.containsKey(member)) {
                return null;
            }
            List<String> sorted = map.entrySet().stream()
                    .sorted(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .toList();
            return (long) sorted.indexOf(member);
        });
        when(setOps.members(any())).thenAnswer(inv -> fakeSets.getOrDefault(inv.getArgument(0), Set.of()));

        doAnswer(inv -> {
            RedisScript<Long> script = inv.getArgument(0);
            List<String> keys = inv.getArgument(1);
            String lua = script.getScriptAsString();

            if (lua.contains("ZSCORE")) {
                String queueKey = keys.get(0);
                String passKey = keys.get(1);
                String activeKey = keys.get(2);
                String seqKey = keys.get(3);
                if (fakePasses.containsKey(passKey)) {
                    return -1L;
                }
                String userId = inv.getArgument(2);
                String eventId = inv.getArgument(3);

                Map<String, Double> queue = fakeZSets.computeIfAbsent(queueKey, k -> new LinkedHashMap<>());
                if (!queue.containsKey(userId)) {
                    long nextSeq = fakeSeqs.merge(seqKey, 1L, Long::sum);
                    queue.put(userId, (double) nextSeq);
                }
                fakeSets.computeIfAbsent(activeKey, k -> new HashSet<>()).add(eventId);

                List<String> sorted = queue.entrySet().stream()
                        .sorted(Comparator.comparingDouble(Map.Entry::getValue))
                        .map(Map.Entry::getKey)
                        .toList();
                return (long) sorted.indexOf(userId);
            }

            // ADMIT_BATCH_SCRIPT
            String queueKey = keys.get(0);
            String activeKey = keys.get(1);
            int limit = Integer.parseInt(inv.getArgument(2));
            String passPrefix = inv.getArgument(3);
            String eventId = inv.getArgument(5);

            Map<String, Double> queue = fakeZSets.computeIfAbsent(queueKey, k -> new LinkedHashMap<>());
            List<String> toAdmit = queue.entrySet().stream()
                    .sorted(Map.Entry.comparingByValue())
                    .limit(limit)
                    .map(Map.Entry::getKey)
                    .toList();
            for (String uid : toAdmit) {
                queue.remove(uid);
                fakePasses.put(passPrefix + uid, "ADMITTED");
            }
            if (queue.isEmpty()) {
                fakeSets.computeIfAbsent(activeKey, k -> new HashSet<>()).remove(eventId);
            }
            return (long) toAdmit.size();
        }).when(redisTemplate).execute(any(RedisScript.class), anyList(), any(Object[].class));
    }

    @Test
    void usersJoinInOrderAndBatchAdmissionGrantsCheckoutPasses() {
        UUID eventId = UUID.randomUUID();
        UUID user1 = UUID.randomUUID();
        UUID user2 = UUID.randomUUID();
        UUID user3 = UUID.randomUUID();

        when(eventRepository.findByIdAndStatus(eventId, EventStatusEnum.PUBLISHED))
                .thenReturn(Optional.of(Event.builder().id(eventId).status(EventStatusEnum.PUBLISHED).build()));

        WaitingRoomStatusDto s1 = waitingRoomService.joinQueue(eventId, user1);
        WaitingRoomStatusDto s2 = waitingRoomService.joinQueue(eventId, user2);
        WaitingRoomStatusDto s3 = waitingRoomService.joinQueue(eventId, user3);

        assertEquals("WAITING", s1.getStatus());
        assertEquals(1L, s1.getPosition());
        assertEquals(2L, s2.getPosition());
        assertEquals(3L, s3.getPosition());

        // Rejoining keeps user1 at position 1
        assertEquals(1L, waitingRoomService.joinQueue(eventId, user1).getPosition());
        assertFalse(waitingRoomService.hasValidCheckoutPass(eventId, user1));

        // Admit batch of 2: user1 & user2 get passes, user3 moves to position 1
        waitingRoomService.admitScheduledBatches();

        assertTrue(waitingRoomService.hasValidCheckoutPass(eventId, user1));
        assertTrue(waitingRoomService.hasValidCheckoutPass(eventId, user2));
        assertFalse(waitingRoomService.hasValidCheckoutPass(eventId, user3));

        WaitingRoomStatusDto status1 = waitingRoomService.getStatus(eventId, user1);
        assertEquals("ADMITTED", status1.getStatus());
        assertEquals(300L, status1.getPassRemainingSeconds());

        WaitingRoomStatusDto status3 = waitingRoomService.getStatus(eventId, user3);
        assertEquals("WAITING", status3.getStatus());
        assertEquals(1L, status3.getPosition());
    }

    @Test
    void redisOutageAllowsFallbackCheckoutPass() {
        when(redisTemplate.hasKey(any())).thenThrow(new RedisConnectionFailureException("Redis down"));
        assertTrue(waitingRoomService.hasValidCheckoutPass(UUID.randomUUID(), UUID.randomUUID()));
    }
}
