package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.exceptions.QrCodeNotFoundException;
import com.eventbook.EventHub.exceptions.TicketNotFoundException;
import com.eventbook.EventHub.repositories.QrCodeRepository;
import com.eventbook.EventHub.repositories.TicketRepository;
import com.eventbook.EventHub.repositories.TicketValidationRespository;
import com.eventbook.EventHub.services.TicketValidationService;
import jakarta.annotation.Nonnull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TicketValidationImpl   implements TicketValidationService{

    private final QrCodeRepository qrCodeRepository;
    private final TicketValidationRespository ticketValidationRespository;
    private final TicketRepository ticketRepository;

    @Override
    @Transactional
    public TicketValidation validateTicketByQrCode(UUID qrCodeId) {
        QrCode qrCode = qrCodeRepository.findByIdAndStatus(qrCodeId , QrCodeStatusEnum.ACTIVE)
                .orElseThrow(() -> new QrCodeNotFoundException(
                        String.format("QR Code with id %s not found", qrCodeId)
                ));

        Ticket ticket = ticketRepository.findByIdWithLock(qrCode.getTicket().getId())
                .orElseThrow(TicketNotFoundException::new);

        return validateTicket(ticket, TicketValidationMethod.QR_SCAN);

    }

    @Nonnull
    private TicketValidation validateTicket(Ticket ticket, TicketValidationMethod ticketValidationMethod) {
        TicketValidation ticketValidation = new TicketValidation();
        ticketValidation.setTicket(ticket);
        ticketValidation.setValidationMethod(ticketValidationMethod);

        boolean alreadyValidated = ticketValidationRespository.existsByTicketIdAndStatus(
                ticket.getId(), TicketValidationStatusEnum.VALID);

        TicketValidationStatusEnum ticketValidationStatus =
                ticket.getStatus() == TicketStatusEnum.PURCHASED && !alreadyValidated
                        ? TicketValidationStatusEnum.VALID
                        : TicketValidationStatusEnum.INVALID;

        ticketValidation.setStatus(ticketValidationStatus);

        return ticketValidationRespository.save(ticketValidation);
    }

    @Override
    @Transactional
    public TicketValidation validateTicketByManually(UUID ticketId) {
        Ticket ticket = ticketRepository.findByIdWithLock(ticketId).orElseThrow(TicketNotFoundException::new);
        return validateTicket(ticket, TicketValidationMethod.MANUAL);
    }
}
