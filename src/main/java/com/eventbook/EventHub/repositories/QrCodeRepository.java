package com.eventbook.EventHub.repositories;

import com.eventbook.EventHub.domain.entity.QrCode;
import com.eventbook.EventHub.domain.entity.QrCodeStatusEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface QrCodeRepository extends JpaRepository<QrCode, UUID> {

    Optional<QrCode> findByTicketIdAndTicketPurchaserId(UUID ticketId, UUID ticketPurchaserId);

    Optional<QrCode> findByIdAndStatus(UUID id, QrCodeStatusEnum status);

    boolean existsByTicketId(UUID ticketId);
}
