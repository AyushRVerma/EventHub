package com.eventbook.EventHub.Config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "eventhub.exchange";
    public static final String DLX_NAME = "eventhub.dlx";
    public static final String WAITLIST_QUEUE = "waitlist.ticket.released.queue";
    public static final String WAITLIST_DLQ = "waitlist.ticket.released.dlq";
    public static final String EMAIL_CONFIRMATION_QUEUE = "email.ticket.confirmation.queue";
    public static final String EMAIL_CONFIRMATION_DLQ = "email.ticket.confirmation.dlq";

    public static final String ROUTING_KEY_TICKET_RELEASED = "ticket.released";
    public static final String ROUTING_KEY_TICKET_PURCHASED = "ticket.purchased";

    @Bean
    public TopicExchange exchange() {
        return new TopicExchange(EXCHANGE_NAME);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_NAME);
    }

    @Bean
    public Queue waitlistQueue() {
        return QueueBuilder.durable(WAITLIST_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_NAME)
                .withArgument("x-dead-letter-routing-key", WAITLIST_DLQ)
                .build();
    }

    @Bean
    public Queue emailConfirmationQueue() {
        return QueueBuilder.durable(EMAIL_CONFIRMATION_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_NAME)
                .withArgument("x-dead-letter-routing-key", EMAIL_CONFIRMATION_DLQ)
                .build();
    }

    @Bean
    public Queue waitlistDeadLetterQueue() {
        return QueueBuilder.durable(WAITLIST_DLQ).build();
    }

    @Bean
    public Queue emailConfirmationDeadLetterQueue() {
        return QueueBuilder.durable(EMAIL_CONFIRMATION_DLQ).build();
    }

    @Bean
    public Binding waitlistBinding(Queue waitlistQueue, TopicExchange exchange) {
        return BindingBuilder.bind(waitlistQueue).to(exchange).with(ROUTING_KEY_TICKET_RELEASED);
    }

    @Bean
    public Binding emailConfirmationBinding(Queue emailConfirmationQueue, TopicExchange exchange) {
        return BindingBuilder.bind(emailConfirmationQueue).to(exchange).with(ROUTING_KEY_TICKET_PURCHASED);
    }

    @Bean
    public Binding waitlistDlqBinding(Queue waitlistDeadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(waitlistDeadLetterQueue).to(deadLetterExchange).with(WAITLIST_DLQ);
    }

    @Bean
    public Binding emailConfirmationDlqBinding(Queue emailConfirmationDeadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(emailConfirmationDeadLetterQueue).to(deadLetterExchange).with(EMAIL_CONFIRMATION_DLQ);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public AmqpTemplate amqpTemplate(ConnectionFactory connectionFactory) {
        final RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setMessageConverter(jsonMessageConverter());
        return rabbitTemplate;
    }
}
