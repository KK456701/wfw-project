package com.shanyan.rider.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;

@Configuration
public class RabbitTopologyConfig {

    public static final String ORDER_EXCHANGE = "order.event.exchange";
    public static final String DISPATCH_QUEUE = "rider.dispatch.queue";
    public static final String DEAD_LETTER_EXCHANGE = "rider.dispatch.dlx";
    public static final String DEAD_LETTER_QUEUE = "rider.dispatch.dlq";

    @Bean
    public TopicExchange orderEventExchange() {
        return new TopicExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange dispatchDeadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue dispatchQueue() {
        return QueueBuilder.durable(DISPATCH_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey("rider.dispatch.dead")
                .build();
    }

    @Bean
    public Queue dispatchDeadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding orderEventBinding(@Qualifier("dispatchQueue") Queue dispatchQueue,
                                     TopicExchange orderEventExchange) {
        return BindingBuilder.bind(dispatchQueue).to(orderEventExchange).with("order.#");
    }

    @Bean
    public Binding deadLetterBinding(
                                     @Qualifier("dispatchDeadLetterQueue") Queue dispatchDeadLetterQueue,
                                     DirectExchange dispatchDeadLetterExchange) {
        return BindingBuilder.bind(dispatchDeadLetterQueue)
                .to(dispatchDeadLetterExchange)
                .with("rider.dispatch.dead");
    }
}
