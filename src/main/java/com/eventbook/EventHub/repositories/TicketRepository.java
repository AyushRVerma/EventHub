package com.eventbook.EventHub.repositories;

import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketStatusEnum;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    int countByTicketTypeIdAndStatusIn(UUID ticketTypeId, Collection<TicketStatusEnum> statuses);

    @Query("SELECT t FROM Ticket t WHERE t.id = :id")
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findByIdWithLock(@Param("id") UUID id);

    Page<Ticket> findByPurchaserId(UUID purchaserId, Pageable pageable);

    Optional<Ticket> findByIdAndPurchaserId(UUID id, UUID purchaserId);

    boolean existsByTicketTypeId(UUID ticketTypeId);

    boolean existsByTicketTypeEventId(UUID eventId);

    long countByTicketTypeEventOrganizerIdAndStatus(UUID organizerId, com.eventbook.EventHub.domain.entity.TicketStatusEnum status);

    @org.springframework.data.jpa.repository.Query("SELECT COALESCE(SUM(t.ticketType.price), 0.0) FROM Ticket t WHERE t.ticketType.event.organizer.id = :organizerId AND t.status = com.eventbook.EventHub.domain.entity.TicketStatusEnum.PURCHASED")
    Double calculateTotalRevenueForOrganizer(@org.springframework.data.repository.query.Param("organizerId") UUID organizerId);

    @Query("SELECT COUNT(DISTINCT t) FROM Ticket t JOIN t.validation v " +
            "WHERE t.ticketType.event.organizer.id = :organizerId " +
            "AND t.status = com.eventbook.EventHub.domain.entity.TicketStatusEnum.PURCHASED " +
            "AND v.status = com.eventbook.EventHub.domain.entity.TicketValidationStatusEnum.VALID")
    Long countValidatedTicketsForOrganizer(@org.springframework.data.repository.query.Param("organizerId") UUID organizerId);
}
