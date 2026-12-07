package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.entity.TicketReservation;
import com.eventbook.EventHub.domain.entity.TicketReservationStatus;
import com.eventbook.EventHub.domain.entity.TicketStatusEnum;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class TicketReservationExpiryService {
    private final TicketReservationRepository reservationRepository;
    private final TicketReservationService reservationService;
    private final OutboxService outboxService;

    @Scheduled(fixedDelayString = "${app.ticket-reservation.scan-delay-ms:60000}")
    @SchedulerLock(name = "ticket_reservation_expiry_scan", lockAtMostFor = "55s", lockAtLeastFor = "10s")
    @Transactional
    public void expireAbandonedReservations() {
        for (TicketReservation reservation : reservationRepository.findExpiredForUpdate(
                TicketReservationStatus.PENDING_PAYMENT, LocalDateTime.now(), PageRequest.of(0, 100))) {
            var ticket = reservation.getTicket();
            reservation.setStatus(TicketReservationStatus.EXPIRED);
            ticket.setStatus(TicketStatusEnum.EXPIRED);
            reservationService.releaseInventory(reservation);
            outboxService.enqueueTicketReleased(ticket.getId(), ticket.getTicketType().getId());
        }
    }
}
