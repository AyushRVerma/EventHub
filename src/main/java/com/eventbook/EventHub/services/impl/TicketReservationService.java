package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.DTOs.CreateRazorpayOrderResponseDto;
import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.exceptions.IdempotencyConflictException;
import com.eventbook.EventHub.exceptions.OrganizerCannotPurchaseTicketException;
import com.eventbook.EventHub.exceptions.TicketSoldOutException;
import com.eventbook.EventHub.exceptions.TicketTypeNotFoundException;
import com.eventbook.EventHub.exceptions.UserNotFoundException;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.repositories.TicketTypeRepository;
import com.eventbook.EventHub.repositories.UserRepository;
import com.eventbook.EventHub.services.RazorpayService;
import com.razorpay.Order;
import com.razorpay.RazorpayException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketReservationService {
    private final UserRepository userRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final TicketRepository ticketRepository;
    private final TicketReservationRepository reservationRepository;
    private final RazorpayService razorpayService;

    @Value("${app.ticket-reservation.timeout-minutes:15}")
    private long timeoutMinutes;

    @Transactional
    public UUID reserve(UUID userId, UUID ticketTypeId, UUID eventId, String idempotencyKey) {
        var existing = reservationRepository.findByPurchaserIdAndIdempotencyKey(userId, idempotencyKey);
        if (existing.isPresent()) {
            validateSameRequest(existing.get(), userId, ticketTypeId, eventId);
            return existing.get().getId();
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("User with id %s not found".formatted(userId)));
        TicketType ticketType = ticketTypeRepository.findById(ticketTypeId)
                .orElseThrow(() -> new TicketTypeNotFoundException(
                        "Ticket type with id %s not found".formatted(ticketTypeId)));
        validateSale(ticketType, eventId, userId);

        if (ticketTypeRepository.reserveOne(ticketTypeId) != 1) {
            // A concurrent retry may have reserved the final seat with this key.
            var concurrentReservation = reservationRepository
                    .findByPurchaserIdAndIdempotencyKey(userId, idempotencyKey);
            if (concurrentReservation.isPresent()) {
                validateSameRequest(concurrentReservation.get(), userId, ticketTypeId, eventId);
                return concurrentReservation.get().getId();
            }
            throw new TicketSoldOutException();
        }

        Ticket ticket = new Ticket();
        ticket.setStatus(TicketStatusEnum.PENDING_PAYMENT);
        ticket.setTicketType(ticketType);
        ticket.setPurchaser(user);
        ticketRepository.save(ticket);

        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(ticketType);
        reservation.setPurchaser(user);
        reservation.setIdempotencyKey(idempotencyKey);
        reservation.setAmountPaise(Math.round(ticketType.getPrice() * 100));
        reservation.setStatus(TicketReservationStatus.PENDING_PAYMENT);
        reservation.setExpiresAt(LocalDateTime.now().plusMinutes(timeoutMinutes));
        reservation.setInventoryHeld(true);
        return reservationRepository.save(reservation).getId();
    }

    @Transactional(readOnly = true)
    public UUID findExisting(UUID userId, UUID ticketTypeId, UUID eventId, String idempotencyKey) {
        TicketReservation reservation = reservationRepository
                .findByPurchaserIdAndIdempotencyKey(userId, idempotencyKey)
                .orElseThrow(() -> new IllegalStateException("Concurrent reservation could not be loaded"));
        validateSameRequest(reservation, userId, ticketTypeId, eventId);
        return reservation.getId();
    }

    @Transactional
    public CreateRazorpayOrderResponseDto ensurePaymentOrder(UUID reservationId) {
        TicketReservation reservation = reservationRepository.findByIdWithLock(reservationId)
                .orElseThrow(() -> new IllegalStateException("Ticket reservation no longer exists"));
        Ticket ticket = reservation.getTicket();
        TicketType ticketType = reservation.getTicketType();
        if ((reservation.getStatus() == TicketReservationStatus.CONFIRMED
                || reservation.getStatus() == TicketReservationStatus.REFUND_PENDING)
                && ticket.getRazorpayOrderId() != null) {
            return response(ticket, reservation.getAmountPaise());
        }
        if (reservation.getStatus() != TicketReservationStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Ticket reservation is " + reservation.getStatus());
        }
        if (!reservation.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new IllegalStateException("Ticket reservation has expired");
        }

        if (ticket.getRazorpayOrderId() == null) {
            try {
                Order order = razorpayService.createOrder(ticket, ticketType, reservation.getAmountPaise());
                ticket.setRazorpayOrderId(order.get("id"));
                ticketRepository.save(ticket);
                return response(ticket, reservation.getAmountPaise());
            } catch (RazorpayException e) {
                throw new IllegalStateException("Failed to create Razorpay payment order", e);
            }
        }
        return response(ticket, reservation.getAmountPaise());
    }

    @Transactional
    public void releaseInventory(TicketReservation reservation) {
        if (!reservation.isInventoryHeld()) {
            return;
        }
        if (ticketTypeRepository.releaseOne(reservation.getTicketType().getId()) != 1) {
            throw new IllegalStateException("Reserved inventory could not be released");
        }
        reservation.setInventoryHeld(false);
        reservationRepository.save(reservation);
    }

    private CreateRazorpayOrderResponseDto response(Ticket ticket, long amountPaise) {
        return CreateRazorpayOrderResponseDto.builder()
                .ticketId(ticket.getId())
                .orderId(ticket.getRazorpayOrderId())
                .amount(amountPaise)
                .currency("INR")
                .keyId(razorpayService.getKeyId())
                .build();
    }

    private void validateSameRequest(TicketReservation reservation, UUID userId,
                                     UUID ticketTypeId, UUID eventId) {
        if (!ticketTypeId.equals(reservation.getTicketType().getId())
                || reservation.getTicketType().getEvent() == null
                || !eventId.equals(reservation.getTicketType().getEvent().getId())) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key was already used for a different ticket purchase");
        }
        assertNotOwnEvent(reservation.getTicketType().getEvent(), userId);
    }

    private void validateSale(TicketType ticketType, UUID eventId, UUID userId) {
        Event event = ticketType.getEvent();
        if (event == null || !eventId.equals(event.getId())) {
            throw new TicketTypeNotFoundException(
                    "Ticket type with id %s does not belong to event %s".formatted(ticketType.getId(), eventId));
        }
        assertNotOwnEvent(event, userId);
        if (event.getStatus() != EventStatusEnum.PUBLISHED) {
            throw new IllegalStateException("Tickets can only be purchased for published events");
        }
        LocalDateTime now = LocalDateTime.now();
        if (event.getSalesStart() != null && now.isBefore(event.getSalesStart())) {
            throw new IllegalStateException("Ticket sales have not started yet");
        }
        if (event.getSalesEnd() != null && now.isAfter(event.getSalesEnd())) {
            throw new IllegalStateException("Ticket sales have ended");
        }
    }

    private void assertNotOwnEvent(Event event, UUID userId) {
        if (event.getOrganizer() != null && userId.equals(event.getOrganizer().getId())) {
            throw new OrganizerCannotPurchaseTicketException(
                    "Organizers cannot purchase tickets for their own events");
        }
    }
}
