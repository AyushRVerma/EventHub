package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.entity.OutboxEventType;
import com.eventbook.EventHub.domain.entity.OutboxMessage;
import com.eventbook.EventHub.domain.events.TicketPurchasedEvent;
import com.eventbook.EventHub.messaging.RabbitMQProducer;
import com.eventbook.EventHub.repositories.OutboxMessageRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxService {
    private final OutboxMessageRepository outboxRepository;
    private final RabbitMQProducer rabbitMQProducer;
    private final ObjectMapper objectMapper;

    public void enqueueTicketPurchased(UUID ticketId, TicketPurchasedEvent event) {
        enqueue("ticket-purchased:" + ticketId, OutboxEventType.TICKET_PURCHASED, write(event));
    }

    public void enqueueTicketReleased(UUID ticketId, UUID ticketTypeId) {
        enqueue("ticket-released:" + ticketId, OutboxEventType.TICKET_RELEASED, ticketTypeId.toString());
    }

    private void enqueue(String eventKey, OutboxEventType type, String payload) {
        if (outboxRepository.existsByEventKey(eventKey)) {
            return;
        }
        OutboxMessage message = new OutboxMessage();
        message.setEventKey(eventKey);
        message.setEventType(type);
        message.setPayload(payload);
        outboxRepository.save(message);
    }

    @Scheduled(fixedDelayString = "${app.outbox.publish-delay-ms:5000}")
    @SchedulerLock(name = "outbox_publish_pending_messages", lockAtMostFor = "30s", lockAtLeastFor = "2s")
    @Transactional
    public void publishPendingMessages() {
        for (OutboxMessage message : outboxRepository.findPendingForUpdate(PageRequest.of(0, 50))) {
            try {
                if (message.getEventType() == OutboxEventType.TICKET_PURCHASED) {
                    rabbitMQProducer.sendTicketPurchasedEvent(
                            objectMapper.readValue(message.getPayload(), TicketPurchasedEvent.class));
                } else {
                    rabbitMQProducer.sendTicketReleasedEvent(UUID.fromString(message.getPayload()));
                }
                message.setProcessedAt(LocalDateTime.now());
                message.setLastError(null);
            } catch (Exception e) {
                message.setAttempts(message.getAttempts() + 1);
                String error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                message.setLastError(error.substring(0, Math.min(error.length(), 250)));
                log.error("Failed to publish outbox message {}", message.getId(), e);
            }
        }
    }

    private String write(TicketPurchasedEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to serialize ticket purchase event", e);
        }
    }
}
