package com.eventbook.EventHub.messaging;

import com.eventbook.EventHub.domain.events.TicketPurchasedEvent;
import com.eventbook.EventHub.services.WaitlistService;
import com.eventbook.EventHub.services.impl.EmailService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RabbitMQEmailFlowTest {
    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final EmailService emailService = new EmailService(mailSender);

    @Test
    void confirmationDeliveryFailurePropagatesThroughRabbitListener() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(MimeMessage.class));
        RabbitMQConsumer consumer = new RabbitMQConsumer(mock(WaitlistService.class), emailService);
        TicketPurchasedEvent event = TicketPurchasedEvent.builder()
                .eventName("Concert")
                .venue("Arena")
                .eventStart("2026-09-23T19:00")
                .ticketTypeName("General")
                .price(100.0)
                .ticketId("ticket-123")
                .recipientEmail("buyer@example.com")
                .build();

        assertThrows(MailSendException.class, () -> consumer.consumeTicketPurchasedEvent(event));
        verify(mailSender).send(any(MimeMessage.class));
    }

    @Test
    void waitlistDeliveryFailurePropagatesToCaller() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(MimeMessage.class));

        assertThrows(MailSendException.class,
                () -> emailService.sendWaitlistNotificationEmail(
                        "Concert", "General", "buyer@example.com"));
        verify(mailSender).send(any(MimeMessage.class));
    }
}
