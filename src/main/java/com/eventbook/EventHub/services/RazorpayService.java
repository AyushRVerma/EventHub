package com.eventbook.EventHub.services;

import com.eventbook.EventHub.domain.entity.Ticket;
import com.eventbook.EventHub.domain.entity.TicketType;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Refund;
import com.razorpay.Utils;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class RazorpayService {

    @Value("${razorpay.key.id:rzp_test_placeholder_key_id}")
    private String keyId;

    @Value("${razorpay.key.secret:placeholder_key_secret}")
    private String keySecret;

    @Value("${razorpay.webhook.secret:placeholder_webhook_secret}")
    private String webhookSecret;

    @Value("${app.razorpay.demo-mode:false}")
    private boolean demoMode;

    public Order createOrder(Ticket ticket, TicketType ticketType, long amountInPaise) throws RazorpayException {
        if (demoMode) {
            String orderId = "order_demo_" + ticket.getId().toString().replace("-", "").substring(0, 14);
            JSONObject demoOrder = new JSONObject()
                    .put("id", orderId)
                    .put("amount", amountInPaise)
                    .put("currency", "INR")
                    .put("receipt", ticket.getId().toString())
                    .put("status", "created");
            return new Order(demoOrder);
        }
        RazorpayClient razorpayClient = new RazorpayClient(keyId, keySecret);

        JSONObject orderRequest = new JSONObject();
        orderRequest.put("amount", amountInPaise);
        orderRequest.put("currency", "INR");
        // Razorpay receipt length must be <= 40 characters (UUID is 36 chars)
        orderRequest.put("receipt", ticket.getId().toString());

        JSONObject notes = new JSONObject();
        notes.put("ticketId", ticket.getId().toString());
        notes.put("ticketTypeId", ticketType.getId().toString());
        notes.put("purchaserId", ticket.getPurchaser().getId().toString());
        orderRequest.put("notes", notes);

        return razorpayClient.orders.create(orderRequest);
    }

    public boolean verifyWebhookSignature(String payload, String signature) {
        try {
            return Utils.verifyWebhookSignature(payload, signature, webhookSecret);
        } catch (RazorpayException e) {
            return false;
        }
    }

    public boolean verifyCheckoutSignature(String orderId, String paymentId, String signature) {
        try {
            JSONObject attributes = new JSONObject();
            attributes.put("razorpay_order_id", orderId);
            attributes.put("razorpay_payment_id", paymentId);
            attributes.put("razorpay_signature", signature);
            return Utils.verifyPaymentSignature(attributes, keySecret);
        } catch (RazorpayException e) {
            return false;
        }
    }

    public Refund refundPayment(String paymentId) throws RazorpayException {
        if (demoMode) {
            String refundId = "rfnd_demo_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
            JSONObject demoRefund = new JSONObject()
                    .put("id", refundId)
                    .put("payment_id", paymentId)
                    .put("status", "processed");
            return new Refund(demoRefund);
        }
        RazorpayClient razorpayClient = new RazorpayClient(keyId, keySecret);
        return razorpayClient.payments.refund(paymentId);
    }

    public String getKeyId() {
        return demoMode ? "rzp_demo_local" : keyId;
    }
}
