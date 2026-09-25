package com.eventbook.EventHub.repositories;

import com.eventbook.EventHub.domain.entity.TicketReservation;
import com.eventbook.EventHub.domain.entity.TicketReservationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TicketReservationRepository extends JpaRepository<TicketReservation, UUID> {
    long countByTicketTypeId(UUID ticketTypeId);

    Optional<TicketReservation> findByPurchaserIdAndIdempotencyKey(UUID purchaserId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TicketReservation r JOIN FETCH r.ticket t JOIN FETCH r.ticketType tt " +
            "JOIN FETCH r.purchaser p WHERE r.id = :id")
    Optional<TicketReservation> findByIdWithLock(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TicketReservation r JOIN FETCH r.ticket t JOIN FETCH r.ticketType tt " +
            "WHERE t.id = :ticketId AND r.purchaser.id = :purchaserId")
    Optional<TicketReservation> findByTicketIdAndPurchaserIdWithLock(
            @Param("ticketId") UUID ticketId, @Param("purchaserId") UUID purchaserId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TicketReservation r JOIN FETCH r.ticket t JOIN FETCH r.ticketType tt " +
            "JOIN FETCH r.purchaser p WHERE t.razorpayOrderId = :orderId")
    Optional<TicketReservation> findByRazorpayOrderIdWithLock(@Param("orderId") String orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TicketReservation r JOIN FETCH r.ticket t JOIN FETCH r.ticketType tt " +
            "WHERE t.razorpayPaymentId = :paymentId")
    Optional<TicketReservation> findByRazorpayPaymentIdWithLock(@Param("paymentId") String paymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM TicketReservation r JOIN FETCH r.ticket t JOIN FETCH r.ticketType tt " +
            "WHERE r.status = :status AND r.expiresAt <= :now ORDER BY r.expiresAt")
    List<TicketReservation> findExpiredForUpdate(
            @Param("status") TicketReservationStatus status,
            @Param("now") LocalDateTime now,
            Pageable pageable);
}
