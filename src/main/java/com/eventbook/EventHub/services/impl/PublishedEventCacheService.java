package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.DTOs.CachedPublishedEventsPage;
import com.eventbook.EventHub.domain.DTOs.GetPublishedEventDetailsResponseDto;
import com.eventbook.EventHub.domain.DTOs.ListPublishedEventResponseDto;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.mappers.EventMapper;
import com.eventbook.EventHub.repositories.EventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Dedicated Spring bean holding @Cacheable lookups for public event reads
 * so cached DTOs stay safely serializable in Redis.
 */
@Service
@RequiredArgsConstructor
public class PublishedEventCacheService {

    private final EventRepository eventRepository;
    private final EventMapper eventMapper;

    @Cacheable(
            value = "published_events",
            key = "#pageable.pageNumber + ':' + #pageable.pageSize + ':' + #pageable.sort.toString()"
    )
    @Transactional(readOnly = true)
    public CachedPublishedEventsPage listPublishedEvents(Pageable pageable) {
        Page<ListPublishedEventResponseDto> page = eventRepository
                .findByStatus(EventStatusEnum.PUBLISHED, pageable)
                .map(eventMapper::toListPublishedEventResponseDto);
        return CachedPublishedEventsPage.from(page);
    }

    @Cacheable(value = "published_event_details", key = "#id", unless = "#result == null")
    @Transactional(readOnly = true)
    public GetPublishedEventDetailsResponseDto getPublishedEventDetails(UUID id) {
        return eventRepository.findByIdAndStatus(id, EventStatusEnum.PUBLISHED)
                .map(eventMapper::toGetPublishedEventDetailsResponseDto)
                .orElse(null);
    }
}
