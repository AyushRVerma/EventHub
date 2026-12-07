package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.DTOs.GetEventDetailsResponseDto;
import com.eventbook.EventHub.domain.DTOs.GetPublishedEventDetailsResponseDto;
import com.eventbook.EventHub.domain.DTOs.ListPublishedEventResponseDto;
import com.eventbook.EventHub.domain.entity.EventStatusEnum;
import com.eventbook.EventHub.domain.models.CreateEventRequest;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.domain.models.UpdateEventRequest;
import com.eventbook.EventHub.domain.models.UpdateTicketTypeRequest;
import com.eventbook.EventHub.exceptions.*;
import com.eventbook.EventHub.mappers.EventMapper;
import com.eventbook.EventHub.repositories.EventRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.services.EventService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventServiceImpl implements EventService {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final EventMapper  eventMapper;
    private final TicketRepository ticketRepository;
    private final PublishedEventCacheService publishedEventCacheService;
    private final RedisInventoryGateService redisInventoryGate;

    @Override
    @Transactional
    @CacheEvict(value = {"published_events", "published_event_details"}, allEntries=true)
    public Event createdEvent(UUID organizerId, CreateEventRequest event) {
        User organizer= userRepository.findById(organizerId)
                .orElseThrow(() -> new UserNotFoundException(
                        String.format("User with id %s not found", organizerId))
                );

        validateEventDates(event.getStart(), event.getEnd(), event.getSalesStart(), event.getSalesEnd());


        Event eventToCreate = new Event();

        List<TicketType> ticketTypesToCreate = event.getTicketTypes().stream().map(
                ticketType -> {
                    TicketType ticketTypeToCreate = new TicketType();
                    ticketTypeToCreate.setName(ticketType.getName());
                    ticketTypeToCreate.setPrice(ticketType.getPrice());
                    ticketTypeToCreate.setDescription(ticketType.getDescription());
                    ticketTypeToCreate.setTotalAvailable(ticketType.getTotalAvailable());
                    ticketTypeToCreate.setAvailableQuantity(ticketType.getTotalAvailable());
                    ticketTypeToCreate.setEvent(eventToCreate);
                    return ticketTypeToCreate;
                }).toList();


        eventToCreate.setName(event.getName());
        eventToCreate.setStart(event.getStart());
        eventToCreate.setEnd(event.getEnd());
        eventToCreate.setVenue(event.getVenue());
        eventToCreate.setSalesStart(event.getSalesStart());
        eventToCreate.setSalesEnd(event.getSalesEnd());
        eventToCreate.setStatus(event.getStatus());
        eventToCreate.setOrganizer(organizer);
        eventToCreate.setTicketTypes(ticketTypesToCreate);

        Event saved = eventRepository.save(eventToCreate);
        syncStockAfterCommit(saved.getTicketTypes(), List.of());
        return saved;

    }

    @Override
    @Transactional(readOnly = true)
    public Page<Event> listEventsForOrganizer(UUID organizerId, Pageable pageable) {
        return eventRepository.findByOrganizerId(organizerId, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Event> getEventForOrganizer(UUID organizerId, UUID id) {
        return eventRepository.findByIdAndOrganizerId(id, organizerId);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"published_events", "published_event_details"}, allEntries=true)
    public Event updateEventForOrganizer(UUID organizerId, UUID id, UpdateEventRequest event) {
        if(event.getId()==null){
            throw new EventUpdateException("Event Id cannot be null");
        }

        if(!id.equals(event.getId())){
            throw new EventUpdateException("Provided id does not match");

        }

        validateEventDates(event.getStart(), event.getEnd(), event.getSalesStart(), event.getSalesEnd());

        Event existingEvent = eventRepository.findByIdAndOrganizerId(id, organizerId)
                .orElseThrow(() -> new EventNotFoundException(
                        String.format("Event with id %s not found", id)));

        existingEvent.setName(event.getName());
        existingEvent.setStart(event.getStart());
        existingEvent.setEnd(event.getEnd());
        existingEvent.setVenue(event.getVenue());
        existingEvent.setSalesStart(event.getSalesStart());
        existingEvent.setSalesEnd(event.getSalesEnd());
        existingEvent.setStatus(event.getStatus());


        Set<UUID> requestTicketTypeIds= event.getTicketTypes()
                .stream()
                .map(UpdateTicketTypeRequest::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());


        List<TicketType> ticketTypesToRemove = existingEvent.getTicketTypes().stream()
                .filter(existingTicketType -> !requestTicketTypeIds.contains(existingTicketType.getId()))
                .toList();
        for (TicketType ticketType : ticketTypesToRemove) {
            if (ticketRepository.existsByTicketTypeId(ticketType.getId())) {
                throw new EventUpdateException(
                        "Ticket types with reservations or purchase history cannot be removed");
            }
        }
        existingEvent.getTicketTypes().removeAll(ticketTypesToRemove);

        Map<UUID, TicketType> existingTicketTypesIndex=existingEvent.getTicketTypes().stream()
                .collect(Collectors.toMap(TicketType::getId, Function.identity()));

        for(UpdateTicketTypeRequest ticketType :  event.getTicketTypes()){
            if(ticketType.getId()==null){
                //create
                TicketType ticketTypeToCreate = new TicketType();
                ticketTypeToCreate.setName(ticketType.getName());
                ticketTypeToCreate.setPrice(ticketType.getPrice());
                ticketTypeToCreate.setDescription(ticketType.getDescription());
                ticketTypeToCreate.setTotalAvailable(ticketType.getTotalAvailable());
                ticketTypeToCreate.setAvailableQuantity(ticketType.getTotalAvailable());
                ticketTypeToCreate.setEvent(existingEvent);
                existingEvent.getTicketTypes().add(ticketTypeToCreate);

            }
            else if(existingTicketTypesIndex.containsKey(ticketType.getId())){
                //update
                TicketType existingTicketType = existingTicketTypesIndex.get(ticketType.getId());

                existingTicketType.setName(ticketType.getName());
                existingTicketType.setPrice(ticketType.getPrice());
                existingTicketType.setDescription(ticketType.getDescription());
                int oldTotal = existingTicketType.getTotalAvailable();
                int oldAvailable = existingTicketType.getAvailableQuantity();
                int activeReservations = oldTotal - oldAvailable;
                if (ticketType.getTotalAvailable() == null
                        || ticketType.getTotalAvailable() < activeReservations) {
                    throw new EventUpdateException(
                            "Ticket capacity cannot be lower than existing reservations and purchases");
                }
                existingTicketType.setAvailableQuantity(
                        oldAvailable + ticketType.getTotalAvailable() - oldTotal);
                existingTicketType.setTotalAvailable(ticketType.getTotalAvailable());

            }

            else{
                throw new TicketTypeNotFoundException(String.format("Ticket Type with id %s not found", ticketType.getId()));
            }


        }

        Event saved = eventRepository.save(existingEvent);
        syncStockAfterCommit(saved.getTicketTypes(), ticketTypesToRemove);
        return saved;
    }

    @Override
    @Transactional
    @CacheEvict(value = {"published_events", "published_event_details"}, allEntries = true)
    public void deleteEventForOrganizer(UUID organizerId, UUID id) {
        Event event = getEventForOrganizer(organizerId, id)
                .orElseThrow(() -> new EventNotFoundException(String.format("Event with id %s not found", id)));
        if (ticketRepository.existsByTicketTypeEventId(id)) {
            throw new EventUpdateException("Events with reservations or purchase history cannot be deleted");
        }
        List<UUID> removedTypeIds = event.getTicketTypes().stream()
                .map(TicketType::getId)
                .filter(Objects::nonNull)
                .toList();
        eventRepository.delete(event);
        deleteStockAfterCommit(removedTypeIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ListPublishedEventResponseDto> listPublishedEvents(Pageable pageable) {
        return publishedEventCacheService.listPublishedEvents(pageable).toPage(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ListPublishedEventResponseDto> searchPublishedEvents(String query, Pageable pageable) {
        return eventRepository.searchEvents(query, pageable)
                .map(eventMapper::toListPublishedEventResponseDto);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<GetPublishedEventDetailsResponseDto> getPublishedEvents(UUID id) {
        return Optional.ofNullable(publishedEventCacheService.getPublishedEventDetails(id));
    }

    private void validateEventDates(
            java.time.LocalDateTime start,
            java.time.LocalDateTime end,
            java.time.LocalDateTime salesStart,
            java.time.LocalDateTime salesEnd) {
        if (start != null && end != null && !start.isBefore(end)) {
            throw new InvalidEventDatesException("Event end date must be after the start date");
        }
        if (salesStart != null && salesEnd != null && !salesStart.isBefore(salesEnd)) {
            throw new InvalidEventDatesException("Event sales end date must be after the event sales start date");
        }
        if (salesEnd != null && start != null && salesEnd.isAfter(start)) {
            throw new InvalidEventDatesException("Ticket sales must end before the event starts");
        }
    }

    private void syncStockAfterCommit(List<TicketType> updatedTypes, List<TicketType> removedTypes) {
        Runnable task = () -> {
            for (TicketType removed : removedTypes) {
                if (removed.getId() != null) {
                    redisInventoryGate.deleteStock(removed.getId());
                }
            }
            for (TicketType ticketType : updatedTypes) {
                if (ticketType.getId() != null && ticketType.getAvailableQuantity() != null) {
                    redisInventoryGate.syncStock(ticketType.getId(), ticketType.getAvailableQuantity());
                }
            }
        };
        runAfterCommit(task);
    }

    private void deleteStockAfterCommit(List<UUID> removedTypeIds) {
        runAfterCommit(() -> removedTypeIds.forEach(redisInventoryGate::deleteStock));
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }


}
