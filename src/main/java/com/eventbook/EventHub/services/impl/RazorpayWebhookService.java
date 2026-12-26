package com.eventbook.EventHub.services.impl;

import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketReservation;
import com.eventbook.EventHub.domain.entity.TicketReservationStatus;
import com.eventbook.EventHub.domain.entity.TicketStatusEnum;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.eventbook.EventHub.domain.entity.User;
import com.eventbook.EventHub.domain.events.TicketPurchasedEvent;
import com.eventbook.EventHub.repositories.QrCodeRepository;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.services.QrCodeService;
import com.eventbook.EventHub.services.RazorpayService;
import com.razorpay.RazorpayException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RazorpayWebhookService {
    private final TicketReservationRepository reservationRepository;
    private final TicketReservationService reservationService;
    private final QrCodeRepository qrCodeRepository;
    private final QrCodeService qrCodeService;
    private final RazorpayService razorpayService;
    private final OutboxService outboxService;

    @Transactional
    public void process(String payload) {
        JSONObject json = new JSONObject(payload);
        String event = json.optString("event");
        if ("payment.captured".equals(event) || "order.paid".equals(event)) {
            processSuccessfulPayment(json);
        } else if ("payment.failed".equals(event)) {
            recordFailedPaymentAttempt(json);
        } else if ("refund.processed".equals(event)) {
            processRefund(json);
        }
    }

    private void processSuccessfulPayment(JSONObject json) {
        JSONObject payment = paymentEntity(json);
        String orderId = payment.optString("order_id");
        String paymentId = payment.optString("id");
        if (orderId.isBlank() || paymentId.isBlank()) {
            throw new IllegalArgumentException("Razorpay payment webhook is missing order or payment ID");
        }

        TicketReservation reservation = reservationRepository.findByRazorpayOrderIdWithLock(orderId)
                .orElseThrow(() -> new IllegalArgumentException("No ticket reservation exists for order " + orderId));
        validatePaymentDetails(reservation, payment);
        confirmCapturedPayment(reservation, paymentId);
    }

    @Transactional
    public Ticket verifyAndConfirmCheckoutPayment(UUID userId, String orderId, String paymentId, String signature) {
        if (orderId == null || orderId.isBlank()
                || paymentId == null || paymentId.isBlank()
                || signature == null || signature.isBlank()) {
            throw new IllegalArgumentException("Razorpay order ID, payment ID, and signature are required");
        }
        if (!razorpayService.verifyCheckoutSignature(orderId, paymentId, signature)) {
            throw new IllegalArgumentException("Invalid Razorpay payment signature");
        }

        TicketReservation reservation = reservationRepository.findByRazorpayOrderIdWithLock(orderId)
                .orElseThrow(() -> new IllegalArgumentException("No ticket reservation exists for order " + orderId));
        if (reservation.getPurchaser() == null || !userId.equals(reservation.getPurchaser().getId())) {
            throw new AccessDeniedException("Reservation does not belong to the current user");
        }
        return confirmCapturedPayment(reservation, paymentId);
    }

    private Ticket confirmCapturedPayment(TicketReservation reservation, String paymentId) {
        Ticket ticket = reservation.getTicket();

        if (ticket.getStatus() == TicketStatusEnum.PURCHASED) {
            if (!paymentId.equals(ticket.getRazorpayPaymentId())) {
                throw new IllegalStateException("Order is already associated with a different payment");
            }
            return ticket;
        }

        if (ticket.getStatus() == TicketStatusEnum.CANCELLED || ticket.getStatus() == TicketStatusEnum.EXPIRED) {
            refundLatePayment(ticket, paymentId);
            return ticket;
        }

        if (ticket.getStatus() != TicketStatusEnum.PENDING_PAYMENT) {
            return ticket;
        }

        ticket.setStatus(TicketStatusEnum.PURCHASED);
        ticket.setRazorpayPaymentId(paymentId);
        reservation.setStatus(TicketReservationStatus.CONFIRMED);
        if (!qrCodeRepository.existsByTicketId(ticket.getId())) {
            qrCodeService.generateQrCode(ticket);
        }

        TicketType ticketType = ticket.getTicketType();
        User user = ticket.getPurchaser();
        TicketPurchasedEvent emailEvent = TicketPurchasedEvent.builder()
                .eventName(ticketType.getEvent().getName())
                .venue(ticketType.getEvent().getVenue())
                .eventStart(ticketType.getEvent().getStart().toString())
                .ticketTypeName(ticketType.getName())
                .price(ticketType.getPrice())
                .ticketId(ticket.getId().toString())
                .recipientEmail(user.getEmail())
                .build();
        outboxService.enqueueTicketPurchased(ticket.getId(), emailEvent);
        return ticket;
    }

    private void recordFailedPaymentAttempt(JSONObject json) {
        JSONObject payment = paymentEntity(json);
        String orderId = payment.optString("order_id");
        String paymentId = payment.optString("id");
        // Keep the reservation PENDING_PAYMENT so the user can retry on the same Razorpay order;
        // TicketReservationExpiryService cleans up abandoned reservations after the timeout window.
        log.warn("Payment attempt {} failed for order {}; keeping reservation pending until expiry", paymentId, orderId);
    }

    private void processRefund(JSONObject json) {
        JSONObject refund = json.getJSONObject("payload").getJSONObject("refund").getJSONObject("entity");
        String paymentId = refund.optString("payment_id");
        if (paymentId.isBlank()) {
            return;
        }
        reservationRepository.findByRazorpayPaymentIdWithLock(paymentId).ifPresent(reservation -> {
            Ticket ticket = reservation.getTicket();
            if (ticket.getStatus() == TicketStatusEnum.PURCHASED
                    || ticket.getStatus() == TicketStatusEnum.REFUND_PENDING) {
                ticket.setStatus(TicketStatusEnum.CANCELLED);
                reservation.setStatus(TicketReservationStatus.CANCELLED);
                reservationService.releaseInventory(reservation);
                outboxService.enqueueTicketReleased(ticket.getId(), ticket.getTicketType().getId());
            }
        });
    }

    private void refundLatePayment(Ticket ticket, String paymentId) {
        if (paymentId.equals(ticket.getRazorpayPaymentId())) {
            return;
        }
        if (ticket.getRazorpayPaymentId() != null) {
            throw new IllegalStateException("Closed reservation has a different payment ID");
        }
        try {
            razorpayService.refundPayment(paymentId);
            ticket.setRazorpayPaymentId(paymentId);
            log.warn("Refunded late payment {} for closed reservation {}", paymentId, ticket.getId());
        } catch (RazorpayException e) {
            throw new IllegalStateException("Unable to refund payment for closed reservation", e);
        }
    }

    private void validatePaymentDetails(TicketReservation reservation, JSONObject payment) {
        long expectedAmount = reservation.getAmountPaise();
        long actualAmount = payment.optLong("amount", -1);
        String currency = payment.optString("currency");
        if (actualAmount != expectedAmount || !"INR".equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("Razorpay payment amount or currency does not match the reservation");
        }
    }

    private JSONObject paymentEntity(JSONObject json) {
        return json.getJSONObject("payload").getJSONObject("payment").getJSONObject("entity");
    }
}
