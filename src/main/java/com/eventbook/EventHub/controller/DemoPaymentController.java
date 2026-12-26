package com.eventbook.EventHub.controller;

import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketReservation;
import com.eventbook.EventHub.exceptions.TicketNotFoundException;
import com.eventbook.EventHub.repositories.TicketReservationRepository;
import com.eventbook.EventHub.services.impl.RazorpayWebhookService;
import lombok.RequiredArgsConstructor;
import org.json.JSONObject;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

import static com.eventbook.EventHub.util.JwtUtil.parseUserId;

/**
 * Local demo checkout confirmation endpoint, active only when {@code app.razorpay.demo-mode=true}.
 */
@RestController
@RequestMapping("/api/v1/demo-payments")
@ConditionalOnProperty(name = "app.razorpay.demo-mode", havingValue = "true")
@RequiredArgsConstructor
public class DemoPaymentController {

    private final TicketReservationRepository reservationRepository;
    private final RazorpayWebhookService webhookService;

    /**
     * Simulates Razorpay's {@code payment.captured} webhook for a demo order owned by the current attendee.
     */
    @PostMapping("/{ticketId}/confirm")
    @PreAuthorize("hasRole('ATTENDEE')")
    @Transactional
    public ResponseEntity<Map<String, String>> confirmDemoPayment(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ticketId) {
        UUID userId = parseUserId(jwt);
        TicketReservation reservation = reservationRepository
                .findByTicketIdAndPurchaserIdWithLock(ticketId, userId)
                .orElseThrow(() -> new TicketNotFoundException("No reservation found for ticket " + ticketId));

        Ticket ticket = reservation.getTicket();
        String orderId = ticket.getRazorpayOrderId();
        if (orderId == null || !orderId.startsWith("order_demo_")) {
            throw new IllegalStateException("Ticket is not associated with a demo payment order");
        }

        String paymentId = "pay_demo_" + ticketId.toString().replace("-", "").substring(0, 14);
        JSONObject payload = new JSONObject()
                .put("event", "payment.captured")
                .put("payload", new JSONObject()
                        .put("payment", new JSONObject()
                                .put("entity", new JSONObject()
                                        .put("id", paymentId)
                                        .put("order_id", orderId)
                                        .put("amount", reservation.getAmountPaise())
                                        .put("currency", "INR")
                                        .put("status", "captured"))));

        webhookService.process(payload.toString());

        return ResponseEntity.ok(Map.of(
                "status", "PURCHASED",
                "ticketId", ticketId.toString(),
                "orderId", orderId,
                "paymentId", paymentId
        ));
    }
}
