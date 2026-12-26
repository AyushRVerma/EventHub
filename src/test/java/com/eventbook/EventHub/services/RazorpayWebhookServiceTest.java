package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.*;
import com.eventbook.EventHub.repositories.QrCodeRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.services.impl.OutboxService;
import com.eventbook.EventHub.services.impl.RazorpayWebhookService;
import com.eventbook.EventHub.services.impl.TicketReservationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RazorpayWebhookServiceTest {
    @Mock TicketReservationRepository reservationRepository;
    @Mock TicketReservationService reservationService;
    @Mock QrCodeRepository qrCodeRepository;
    @Mock QrCodeService qrCodeService;
    @Mock RazorpayService razorpayService;
    @Mock OutboxService outboxService;
    @InjectMocks RazorpayWebhookService service;

    @Test
    void successfulPaymentConfirmsReservationAndCreatesDurableNotification() {
        UUID ticketId = UUID.randomUUID();
        Event event = Event.builder().name("Concert").venue("Arena").start(LocalDateTime.now()).build();
        TicketType type = TicketType.builder().price(150.0).name("General").event(event).build();
        User purchaser = new User();
        purchaser.setEmail("buyer@example.com");
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PENDING_PAYMENT)
                .razorpayOrderId("order_123").ticketType(type).purchaser(purchaser).build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(type);
        reservation.setPurchaser(purchaser);
        reservation.setStatus(TicketReservationStatus.PENDING_PAYMENT);
        reservation.setAmountPaise(10000);
        when(reservationRepository.findByRazorpayOrderIdWithLock("order_123"))
                .thenReturn(Optional.of(reservation));
        when(qrCodeRepository.existsByTicketId(ticketId)).thenReturn(false);

        service.process("""
                {"event":"payment.captured","payload":{"payment":{"entity":{
                  "id":"pay_123","order_id":"order_123","amount":10000,"currency":"INR"
                }}}}
                """);

        assertEquals(TicketStatusEnum.PURCHASED, ticket.getStatus());
        assertEquals(TicketReservationStatus.CONFIRMED, reservation.getStatus());
        assertEquals("pay_123", ticket.getRazorpayPaymentId());
        verify(qrCodeService).generateQrCode(ticket);
        verify(outboxService).enqueueTicketPurchased(
                org.mockito.ArgumentMatchers.eq(ticketId), any());
    }

    @Test
    void failedPaymentKeepsReservationPendingSoRetryCanSucceedWithoutRefund() {
        UUID ticketId = UUID.randomUUID();
        Event event = Event.builder().name("Concert").venue("Arena").start(LocalDateTime.now()).build();
        TicketType type = TicketType.builder().price(150.0).name("General").event(event).build();
        User purchaser = new User();
        purchaser.setEmail("buyer@example.com");
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PENDING_PAYMENT)
                .razorpayOrderId("order_retry").ticketType(type).purchaser(purchaser).build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(type);
        reservation.setPurchaser(purchaser);
        reservation.setStatus(TicketReservationStatus.PENDING_PAYMENT);
        reservation.setAmountPaise(10000);
        when(reservationRepository.findByRazorpayOrderIdWithLock("order_retry"))
                .thenReturn(Optional.of(reservation));
        when(qrCodeRepository.existsByTicketId(ticketId)).thenReturn(false);

        service.process("""
                {"event":"payment.failed","payload":{"payment":{"entity":{
                  "id":"pay_fail_1","order_id":"order_retry","amount":10000,"currency":"INR"
                }}}}
                """);

        assertEquals(TicketStatusEnum.PENDING_PAYMENT, ticket.getStatus());
        assertEquals(TicketReservationStatus.PENDING_PAYMENT, reservation.getStatus());
        verify(reservationService, never()).releaseInventory(any());
        verify(outboxService, never()).enqueueTicketReleased(any(), any());

        service.process("""
                {"event":"payment.captured","payload":{"payment":{"entity":{
                  "id":"pay_ok_2","order_id":"order_retry","amount":10000,"currency":"INR"
                }}}}
                """);

        assertEquals(TicketStatusEnum.PURCHASED, ticket.getStatus());
        assertEquals(TicketReservationStatus.CONFIRMED, reservation.getStatus());
        assertEquals("pay_ok_2", ticket.getRazorpayPaymentId());
        verifyNoInteractions(razorpayService);
        verify(qrCodeService).generateQrCode(ticket);
    }

    @Test
    void checkoutVerificationConfirmsTicketWhenSignatureIsValid() {
        UUID userId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();
        Event event = Event.builder().name("Concert").venue("Arena").start(LocalDateTime.now().plusDays(1)).build();
        TicketType type = TicketType.builder().price(2499.0).name("Fan Pit").event(event).build();
        User purchaser = new User();
        purchaser.setId(userId);
        purchaser.setEmail("buyer@example.com");
        Ticket ticket = Ticket.builder().id(ticketId).status(TicketStatusEnum.PENDING_PAYMENT)
                .razorpayOrderId("order_verify").ticketType(type).purchaser(purchaser).build();
        TicketReservation reservation = new TicketReservation();
        reservation.setTicket(ticket);
        reservation.setTicketType(type);
        reservation.setPurchaser(purchaser);
        reservation.setStatus(TicketReservationStatus.PENDING_PAYMENT);
        reservation.setAmountPaise(249900);
        when(razorpayService.verifyCheckoutSignature("order_verify", "pay_verify", "sig_ok")).thenReturn(true);
        when(reservationRepository.findByRazorpayOrderIdWithLock("order_verify"))
                .thenReturn(Optional.of(reservation));
        when(qrCodeRepository.existsByTicketId(ticketId)).thenReturn(false);

        Ticket confirmed = service.verifyAndConfirmCheckoutPayment(userId, "order_verify", "pay_verify", "sig_ok");

        assertEquals(TicketStatusEnum.PURCHASED, confirmed.getStatus());
        assertEquals(TicketReservationStatus.CONFIRMED, reservation.getStatus());
        assertEquals("pay_verify", confirmed.getRazorpayPaymentId());
        verify(qrCodeService).generateQrCode(ticket);
        verify(outboxService).enqueueTicketPurchased(org.mockito.ArgumentMatchers.eq(ticketId), any());
    }

    @Test
    void checkoutVerificationRejectsInvalidSignatureOrWrongUser() {
        UUID userId = UUID.randomUUID();
        when(razorpayService.verifyCheckoutSignature("order_bad", "pay_bad", "sig_bad")).thenReturn(false);

        assertThrows(IllegalArgumentException.class,
                () -> service.verifyAndConfirmCheckoutPayment(userId, "order_bad", "pay_bad", "sig_bad"));

        User other = new User();
        other.setId(UUID.randomUUID());
        TicketReservation reservation = new TicketReservation();
        reservation.setPurchaser(other);
        when(razorpayService.verifyCheckoutSignature("order_other", "pay_other", "sig_ok")).thenReturn(true);
        when(reservationRepository.findByRazorpayOrderIdWithLock("order_other"))
                .thenReturn(Optional.of(reservation));

        assertThrows(AccessDeniedException.class,
                () -> service.verifyAndConfirmCheckoutPayment(userId, "order_other", "pay_other", "sig_ok"));
    }
}
