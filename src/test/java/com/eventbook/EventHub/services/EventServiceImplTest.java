package com.eventbook.EventHub.services;


import com.eventbook.EventHub.Config.RedisConfig;
import com.eventbook.EventHub.domain.DTOs.CachedPublishedEventsPage;
import com.eventbook.EventHub.domain.DTOs.GetPublishedEventDetailsResponseDto;
import com.eventbook.EventHub.domain.DTOs.GetPublishedEventDetailsTicketTypesResponseDto;
import com.eventbook.EventHub.domain.DTOs.ListPublishedEventResponseDto;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.mappers.EventMapper;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.services.impl.EventServiceImpl;
import com.eventbook.EventHub.services.impl.PublishedEventCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class EventServiceImplTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventMapper eventMapper;

    private PublishedEventCacheService cacheService;
    private EventServiceImpl eventService;

    private UUID eventId;
    private Event mockEvent;
    private GetPublishedEventDetailsResponseDto mockDto;

    @BeforeEach
    void setUp() {
        cacheService = new PublishedEventCacheService(eventRepository, eventMapper);
        eventService = new EventServiceImpl(null, eventRepository, eventMapper, null, cacheService, null);

        eventId = UUID.randomUUID();
        mockEvent = new Event();
        mockEvent.setId(eventId);
        mockEvent.setName("TestEvent");
        mockEvent.setStatus(EventStatusEnum.PUBLISHED);

        mockDto = new GetPublishedEventDetailsResponseDto();
        mockDto.setId(eventId);
        mockDto.setName("TestEvent");
    }

    @Test
    void getPublishedEvents_WhenEventExistsAndIsPublished_ShouldReturnEvent() {
        when(eventRepository.findByIdAndStatus(eventId, EventStatusEnum.PUBLISHED))
                .thenReturn(Optional.of(mockEvent));

        when(eventMapper.toGetPublishedEventDetailsResponseDto(mockEvent))
                .thenReturn(mockDto);

        Optional<GetPublishedEventDetailsResponseDto> result = eventService.getPublishedEvents(eventId);

        assertTrue(result.isPresent());
        assertEquals("TestEvent", result.get().getName());
        assertEquals(eventId, result.get().getId());

        verify(eventRepository).findByIdAndStatus(eventId, EventStatusEnum.PUBLISHED);
        verify(eventMapper).toGetPublishedEventDetailsResponseDto(mockEvent);
    }

    @Test
    void getPublishedEvents_WhenEventDoesNotExist_ShouldReturnEmpty() {
        when(eventRepository.findByIdAndStatus(eventId, EventStatusEnum.PUBLISHED))
                .thenReturn(Optional.empty());

        Optional<GetPublishedEventDetailsResponseDto> result = eventService.getPublishedEvents(eventId);

        assertFalse(result.isPresent());

        verify(eventRepository, times(1)).findByIdAndStatus(eventId, EventStatusEnum.PUBLISHED);
        verify(eventMapper, never()).toGetPublishedEventDetailsResponseDto(any());
    }

    @Test
    void listPublishedEvents_ShouldWrapPageInCacheSerializableDto() {
        PageRequest pageable = PageRequest.of(0, 10, Sort.by("start").ascending());
        ListPublishedEventResponseDto item = new ListPublishedEventResponseDto(
                eventId,
                "TestEvent",
                LocalDateTime.of(2026, 12, 10, 18, 0),
                LocalDateTime.of(2026, 12, 10, 21, 0),
                "Main Arena"
        );
        when(eventRepository.findByStatus(EventStatusEnum.PUBLISHED, pageable))
                .thenReturn(new PageImpl<>(List.of(mockEvent), pageable, 1));
        when(eventMapper.toListPublishedEventResponseDto(mockEvent)).thenReturn(item);

        Page<ListPublishedEventResponseDto> result = eventService.listPublishedEvents(pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals("TestEvent", result.getContent().get(0).getName());
    }

    @Test
    void redisSerializer_ShouldRoundTripCachedPublishedEventsPageAndDetails() {
        GenericJackson2JsonRedisSerializer serializer = new RedisConfig().redisValueSerializer();
        PageRequest pageable = PageRequest.of(0, 10, Sort.by("start").ascending());

        ListPublishedEventResponseDto item = new ListPublishedEventResponseDto(
                eventId,
                "Music Night",
                LocalDateTime.of(2026, 12, 20, 19, 0),
                LocalDateTime.of(2026, 12, 20, 22, 0),
                "City Hall"
        );
        CachedPublishedEventsPage cachedPage = CachedPublishedEventsPage.from(
                new PageImpl<>(List.of(item), pageable, 1)
        );

        byte[] serializedPage = serializer.serialize(cachedPage);
        Object deserializedPage = serializer.deserialize(serializedPage);
        assertInstanceOf(CachedPublishedEventsPage.class, deserializedPage);
        Page<ListPublishedEventResponseDto> restoredPage =
                ((CachedPublishedEventsPage) deserializedPage).toPage(pageable);
        assertEquals(1, restoredPage.getTotalElements());
        assertEquals("Music Night", restoredPage.getContent().get(0).getName());

        GetPublishedEventDetailsResponseDto details = new GetPublishedEventDetailsResponseDto(
                eventId,
                "Music Night",
                LocalDateTime.of(2026, 12, 20, 19, 0),
                LocalDateTime.of(2026, 12, 20, 22, 0),
                "City Hall",
                List.of(new GetPublishedEventDetailsTicketTypesResponseDto(
                        UUID.randomUUID(), "VIP", 1500.0, "Front row"))
        );

        byte[] serializedDetails = serializer.serialize(details);
        Object deserializedDetails = serializer.deserialize(serializedDetails);
        assertInstanceOf(GetPublishedEventDetailsResponseDto.class, deserializedDetails);
        assertEquals("VIP",
                ((GetPublishedEventDetailsResponseDto) deserializedDetails).getTicketTypes().get(0).getName());
    }
}
