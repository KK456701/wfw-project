package com.shanyan.order.job;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyan.order.OrderApplication;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
                "shanyan.outbox.batch-size=100",
                "shanyan.outbox.confirm-timeout=2s",
                "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
                "logging.level.com.shanyan.order=ERROR"
        })
class OutboxRecoveryBenchmarkIT {

    private static final int MESSAGE_COUNT = 1_000;
    private static final int OUTAGE_SECONDS = 60;
    private static final int AMQP_PORT = 5672;
    private static final String USERNAME = "benchmark";
    private static final String PASSWORD = "benchmark";
    private static final String EXCHANGE = "order.event.exchange";
    private static final String QUEUE = "outbox.benchmark.queue";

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
    private LocalMessageRelayJob relayJob;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private ObjectMapper objectMapper;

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
    void recoversOneThousandMessagesAfterSixtySecondRabbitOutage() throws Exception {
        RABBIT.getDockerClient().pauseContainerCmd(RABBIT.getContainerId()).exec();
        try {
            insertBacklog();
            Thread.sleep(Duration.ofSeconds(OUTAGE_SECONDS).toMillis());
        } finally {
            RABBIT.getDockerClient().unpauseContainerCmd(RABBIT.getContainerId()).exec();
        }

        long recoveryStarted = System.nanoTime();
        long deadline = System.nanoTime() + Duration.ofMinutes(2).toNanos();
        int sent;
        do {
            relayJob.relayMessages();
            sent = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM tb_local_message WHERE status = 1", Integer.class);
        } while (sent < MESSAGE_COUNT && System.nanoTime() < deadline);

        Set<Long> uniqueMessageIds = new HashSet<>();
        int delivered = 0;
        while (delivered < MESSAGE_COUNT && System.nanoTime() < deadline) {
            Object payload = rabbitTemplate.receiveAndConvert(QUEUE, 1_000);
            if (payload == null) {
                continue;
            }
            Map<?, ?> event = objectMapper.readValue(payload.toString(), Map.class);
            uniqueMessageIds.add(((Number) event.get("msgId")).longValue());
            delivered++;
        }
        double recoverySeconds = (System.nanoTime() - recoveryStarted) / 1_000_000_000.0;
        int lost = MESSAGE_COUNT - uniqueMessageIds.size();
        int duplicateDeliveries = delivered - uniqueMessageIds.size();

        assertEquals(MESSAGE_COUNT, sent);
        assertEquals(MESSAGE_COUNT, uniqueMessageIds.size());
        assertEquals(0, lost);
        writeReport(recoverySeconds, delivered, lost, duplicateDeliveries);
    }

    private void insertBacklog() {
        Date now = new Date();
        List<Object[]> rows = new ArrayList<>(MESSAGE_COUNT);
        for (long id = 1; id <= MESSAGE_COUNT; id++) {
            rows.add(new Object[]{id, EXCHANGE, "order.created",
                    "{\"msgId\":" + id + ",\"orderId\":" + (10_000 + id)
                            + ",\"userId\":1001,\"pickupLongitude\":116.397,"
                            + "\"pickupLatitude\":39.908,\"occurredAtEpochMillis\":1}",
                    now, now, now});
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO tb_local_message(
                  id, exchange, routing_key, message_content, status, retry_count,
                  next_retry_time, create_time, update_time)
                VALUES (?, ?, ?, ?, 0, 0, ?, ?, ?)
                """, rows);
    }

    private void writeReport(double recoverySeconds, int delivered,
                             int lost, int duplicateDeliveries) throws Exception {
        Path directory = Path.of("target", "benchmark");
        Files.createDirectories(directory);
        Map<String, Object> report = new HashMap<>();
        report.put("runner", System.getenv().getOrDefault("RUNNER_NAME", "local"));
        report.put("messages", MESSAGE_COUNT);
        report.put("rabbitOutageSeconds", OUTAGE_SECONDS);
        report.put("recoverySeconds", recoverySeconds);
        report.put("delivered", delivered);
        report.put("messageLoss", lost);
        report.put("duplicateDeliveries", duplicateDeliveries);
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(
                directory.resolve("outbox-recovery.json").toFile(), report);
        String markdown = """
                # RabbitMQ 故障恢复实测

                - Runner：%s
                - RabbitMQ 中断：%d 秒
                - 积压消息：%d 条
                - 恢复后补发完成：%.3f 秒
                - 消息丢失：%d 条
                - 重复投递：%d 条
                """.formatted(report.get("runner"), OUTAGE_SECONDS, MESSAGE_COUNT,
                recoverySeconds, lost, duplicateDeliveries);
        Files.writeString(directory.resolve("outbox-recovery.md"), markdown);
    }
}
