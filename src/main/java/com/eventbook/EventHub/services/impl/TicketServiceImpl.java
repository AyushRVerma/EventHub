package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.Event;
import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.TicketValidationStatusEnum;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.repositories.TicketValidationRespository;
import com.eventbook.EventHub.services.TicketService;
import com.eventbook.EventHub.services.RazorpayService;
import com.razorpay.RazorpayException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import com.eventbook.EventHub.domain.DTOs.TicketCancellationResponseDto;
import com.eventbook.EventHub.domain.entity.TicketStatusEnum;
import com.eventbook.EventHub.domain.entity.TicketReservation;
import com.eventbook.EventHub.domain.entity.TicketReservationStatus;
import com.eventbook.EventHub.exceptions.TicketNotFoundException;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TicketServiceImpl implements TicketService {

    private final TicketRepository ticketRepository;
    private final TicketReservationRepository reservationRepository;
    private final TicketValidationRespository ticketValidationRepository;
    private final TicketReservationService reservationService;
    private final OutboxService outboxService;
    private final RazorpayService razorpayService;

    @Override
    @Transactional(readOnly = true)
    public Page<Ticket> listTicketForUser(UUID userId, Pageable pageable) {
        return ticketRepository.findByPurchaserId(userId,pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Ticket> getTicketForUser(UUID userId,UUID ticketId) {
        return ticketRepository.findByIdAndPurchaserId(ticketId,userId);
    }

    @Override
    @Transactional
    public TicketCancellationResponseDto cancelTicket(UUID userId, UUID ticketId) {
        TicketReservation reservation = reservationRepository
                .findByTicketIdAndPurchaserIdWithLock(ticketId, userId)
                .orElseThrow(() -> new TicketNotFoundException("Ticket not found for current user"));
        Ticket ticket = reservation.getTicket();

        if (ticket.getStatus() == TicketStatusEnum.CANCELLED
                || ticket.getStatus() == TicketStatusEnum.EXPIRED
                || ticket.getStatus() == TicketStatusEnum.REFUND_PENDING) {
            throw new IllegalStateException("Ticket is already " + ticket.getStatus());
        }

        if (ticketValidationRepository.existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatusEnum.VALID)) {
            throw new IllegalStateException("Used tickets cannot be cancelled or refunded");
        }

        TicketType ticketType = ticket.getTicketType() != null ? ticket.getTicketType() : reservation.getTicketType();
        Event event = ticketType != null ? ticketType.getEvent() : null;
        if (event != null && event.getStart() != null && !LocalDateTime.now().isBefore(event.getStart())) {
            throw new IllegalStateException("Tickets cannot be cancelled after the event has started");
        }

        boolean purchased = ticket.getStatus() == TicketStatusEnum.PURCHASED;
        if (purchased) {
            if (ticket.getRazorpayPaymentId() == null || ticket.getRazorpayPaymentId().isBlank()) {
                throw new IllegalStateException("Purchased ticket has no payment ID and cannot be refunded automatically");
            }
            try {
                razorpayService.refundPayment(ticket.getRazorpayPaymentId());
            } catch (RazorpayException e) {
                throw new IllegalStateException("Razorpay refund could not be initiated", e);
            }
        }

        ticket.setStatus(purchased ? TicketStatusEnum.REFUND_PENDING : TicketStatusEnum.CANCELLED);
        reservation.setStatus(purchased
                ? TicketReservationStatus.REFUND_PENDING
                : TicketReservationStatus.CANCELLED);
        Ticket savedTicket = ticketRepository.save(ticket);

        if (!purchased && savedTicket.getTicketType() != null) {
            reservationService.releaseInventory(reservation);
            outboxService.enqueueTicketReleased(savedTicket.getId(), savedTicket.getTicketType().getId());
        }

        return TicketCancellationResponseDto.builder()
                .ticketId(savedTicket.getId())
                .status(savedTicket.getStatus())
                .message(!purchased
                        ? "Pending reservation cancelled successfully."
                        : "Ticket cancelled successfully. Refund initiated to original payment method.")
                .build();
    }
}
