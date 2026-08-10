package com.shanyan.rider.config;

import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class RabbitTopologyIT {

    private static final int AMQP_PORT = 5672;
    private static final String USERNAME = "integration";
    private static final String PASSWORD = "integration";

    @Container
    static final GenericContainer<?> RABBITMQ = new GenericContainer<>(
            DockerImageName.parse("rabbitmq:4.1.3-alpine"))
            .withEnv("RABBITMQ_DEFAULT_USER", USERNAME)
            .withEnv("RABBITMQ_DEFAULT_PASS", PASSWORD)
            .withExposedPorts(AMQP_PORT);

    private static CachingConnectionFactory connectionFactory;
    private static RabbitAdmin rabbitAdmin;
    private static RabbitTemplate rabbitTemplate;

    @BeforeAll
    static void connectAndDeclareTopology() {
        connectionFactory = new CachingConnectionFactory(
                RABBITMQ.getHost(), RABBITMQ.getMappedPort(AMQP_PORT));
        connectionFactory.setUsername(USERNAME);
        connectionFactory.setPassword(PASSWORD);

        rabbitAdmin = new RabbitAdmin(connectionFactory);
        rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setReceiveTimeout(5_000);

        RabbitTopologyConfig topology = new RabbitTopologyConfig();
        TopicExchange orderExchange = topology.orderEventExchange();
        DirectExchange deadLetterExchange = topology.dispatchDeadLetterExchange();
        Queue dispatchQueue = topology.dispatchQueue();
        Queue deadLetterQueue = topology.dispatchDeadLetterQueue();
        Binding orderBinding = topology.orderEventBinding(dispatchQueue, orderExchange);
        Binding deadLetterBinding = topology.deadLetterBinding(deadLetterQueue, deadLetterExchange);

        rabbitAdmin.declareExchange(orderExchange);
        rabbitAdmin.declareExchange(deadLetterExchange);
        rabbitAdmin.declareQueue(dispatchQueue);
        rabbitAdmin.declareQueue(deadLetterQueue);
        rabbitAdmin.declareBinding(orderBinding);
        rabbitAdmin.declareBinding(deadLetterBinding);
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @BeforeEach
    void purgeQueues() {
        rabbitAdmin.purgeQueue(RabbitTopologyConfig.DISPATCH_QUEUE, false);
        rabbitAdmin.purgeQueue(RabbitTopologyConfig.DEAD_LETTER_QUEUE, false);
    }

    @Test
    void routesOrderCreatedEventToDispatchQueue() {
        rabbitTemplate.convertAndSend(
                RabbitTopologyConfig.ORDER_EXCHANGE, "order.created", "order-message");

        assertEquals("order-message",
                rabbitTemplate.receiveAndConvert(RabbitTopologyConfig.DISPATCH_QUEUE, 5_000));
    }

    @Test
    void rejectedDispatchMessageMovesToDeadLetterQueue() {
        rabbitTemplate.convertAndSend(
                RabbitTopologyConfig.ORDER_EXCHANGE, "order.created", "rejected-message");

        Boolean rejected = rabbitTemplate.execute(channel -> {
            GetResponse response = null;
            long deadline = System.currentTimeMillis() + 5_000;
            while (response == null && System.currentTimeMillis() < deadline) {
                response = channel.basicGet(RabbitTopologyConfig.DISPATCH_QUEUE, false);
                if (response == null) {
                    Thread.sleep(50);
                }
            }
            if (response == null) {
                return false;
            }
            channel.basicReject(response.getEnvelope().getDeliveryTag(), false);
            return true;
        });

        assertTrue(Boolean.TRUE.equals(rejected));
        assertEquals("rejected-message",
                rabbitTemplate.receiveAndConvert(RabbitTopologyConfig.DEAD_LETTER_QUEUE, 5_000));
    }
}
