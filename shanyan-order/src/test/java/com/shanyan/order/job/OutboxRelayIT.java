package com.shanyan.order.job;

import com.shanyan.order.OrderApplication;
import com.shanyan.order.entity.LocalMessage;
import com.shanyan.order.mapper.LocalMessageMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(
        classes = OrderApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.discovery.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "spring.rabbitmq.publisher-confirm-type=correlated",
                "spring.rabbitmq.publisher-returns=true",
                "spring.rabbitmq.template.mandatory=true",
                "seata.enabled=false",
                "SHANYAN_JWT_SECRET=test-only-jwt-secret-with-at-least-32-bytes",
                "shanyan.internal-secret=test-only-internal-secret-with-32-bytes",
                "shanyan.outbox.poll-interval=3600000",
                "shanyan.outbox.confirm-timeout=2s",
                "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
                "logging.level.com.shanyan.order=ERROR"
        })
class OutboxRelayIT {

    private static final int AMQP_PORT = 5672;
    private static final String USERNAME = "integration";
    private static final String PASSWORD = "integration";
    private static final String EXCHANGE = "order.event.exchange";
    private static final String QUEUE = "outbox.test.queue";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.6")
            .withDatabaseName("shanyan_order")
            .withUsername("test")
            .withPassword("test");

    @Container
    static final GenericContainer<?> RABBIT = new GenericContainer<>(
            DockerImageName.parse("rabbitmq:4.1.3-alpine"))
            .withEnv("RABBITMQ_DEFAULT_USER", USERNAME)
            .withEnv("RABBITMQ_DEFAULT_PASS", PASSWORD)
            .withExposedPorts(AMQP_PORT);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", () -> RABBIT.getMappedPort(AMQP_PORT));
        registry.add("spring.rabbitmq.username", () -> USERNAME);
        registry.add("spring.rabbitmq.password", () -> PASSWORD);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private LocalMessageMapper messageMapper;

    @Autowired
    private LocalMessageRelayJob relayJob;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void reset() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS tb_local_message");
        jdbcTemplate.execute("""
                CREATE TABLE tb_local_message (
                  id BIGINT NOT NULL,
                  exchange VARCHAR(255) NOT NULL,
                  routing_key VARCHAR(255) NOT NULL,
                  message_content TEXT NOT NULL,
                  status INT NOT NULL DEFAULT 0,
                  retry_count INT NOT NULL DEFAULT 0,
                  next_retry_time DATETIME NOT NULL,
                  last_error VARCHAR(500) DEFAULT NULL,
                  published_at DATETIME DEFAULT NULL,
                  create_time DATETIME NOT NULL,
                  update_time DATETIME NOT NULL,
                  PRIMARY KEY (id),
                  KEY idx_local_message_relay (status, next_retry_time, create_time)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        TopicExchange exchange = new TopicExchange(EXCHANGE, true, false);
        Queue queue = QueueBuilder.durable(QUEUE).build();
        rabbitAdmin.declareExchange(exchange);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(exchange).with("order.created"));
        rabbitAdmin.purgeQueue(QUEUE, false);
    }

    @Test
    void marksMessagePublishedOnlyAfterBrokerConfirm() {
        messageMapper.insert(message(1001L, "order.created"));

        relayJob.relayMessages();

        assertEquals("{\"msgId\":1001}", rabbitTemplate.receiveAndConvert(QUEUE, 5_000));
        LocalMessage stored = messageMapper.selectById(1001L);
        assertEquals(1, stored.getStatus());
        assertNotNull(stored.getPublishedAt());
    }

    @Test
    void schedulesRetryWhenMandatoryMessageCannotBeRouted() {
        messageMapper.insert(message(1002L, "unmatched.route"));

        relayJob.relayMessages();

        LocalMessage stored = messageMapper.selectById(1002L);
        assertEquals(2, stored.getStatus());
        assertEquals(1, stored.getRetryCount());
        assertNotNull(stored.getLastError());
        assertTrue(stored.getNextRetryTime().after(stored.getUpdateTime()));
    }

    private LocalMessage message(Long id, String routingKey) {
        Date now = new Date();
        LocalMessage message = new LocalMessage();
        message.setId(id);
        message.setExchange(EXCHANGE);
        message.setRoutingKey(routingKey);
        message.setMessageContent("{\"msgId\":" + id + "}");
        message.setStatus(0);
        message.setRetryCount(0);
        // The production scheduler has an initial delay; make this fixture unambiguously
        // due so DATETIME precision cannot make an immediate manual relay flaky.
        message.setNextRetryTime(new Date(now.getTime() - 1_000));
        message.setCreateTime(now);
        message.setUpdateTime(now);
        return message;
    }
}
