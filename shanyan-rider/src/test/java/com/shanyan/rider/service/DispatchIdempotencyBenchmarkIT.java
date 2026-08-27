package com.shanyan.rider.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.shanyan.rider.RiderApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(
        classes = RiderApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.discovery.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.rabbitmq.listener.simple.auto-startup=false",
                "SHANYAN_JWT_SECRET=test-only-jwt-secret-with-at-least-32-bytes",
                "shanyan.internal-secret=test-only-internal-secret-with-32-bytes",
                "shanyan.dispatch.poll-interval=3600000",
                "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
                "logging.level.com.shanyan.rider=ERROR"
        })
class DispatchIdempotencyBenchmarkIT {

    private static final int UNIQUE_MESSAGES = 1_000;

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.6")
            .withDatabaseName("shanyan_rider")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    private DispatchEventProcessor processor;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private RiderDispatchService dispatchService;

    @BeforeEach
    void resetSchema() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS tb_rider_idempotent");
        jdbcTemplate.execute("""
                CREATE TABLE tb_rider_idempotent (
                  msg_id VARCHAR(128) NOT NULL,
                  status TINYINT NOT NULL DEFAULT 0,
                  order_id BIGINT NOT NULL,
                  rider_id BIGINT DEFAULT NULL,
                  event_payload TEXT NOT NULL,
                  retry_count INT NOT NULL DEFAULT 0,
                  next_retry_time DATETIME NOT NULL,
                  last_error VARCHAR(500) DEFAULT NULL,
                  create_time DATETIME NOT NULL,
                  update_time DATETIME NOT NULL,
                  PRIMARY KEY (msg_id),
                  KEY idx_dispatch_retry (status, next_retry_time)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        Mockito.reset(dispatchService);
    }

    @Test
    void duplicateDeliveryDoesNotRepeatBusinessExecution() throws Exception {
        when(dispatchService.dispatch(any())).thenReturn(9001L);
        long started = System.nanoTime();
        for (long id = 1; id <= UNIQUE_MESSAGES; id++) {
            String payload = objectMapper.writeValueAsString(new OrderCreatedEvent(
                    id, 10_000 + id, 1001L, new BigDecimal("116.397"),
                    new BigDecimal("39.908"), 1L));
            processor.accept(payload);
            processor.accept(payload);
        }
        double elapsedSeconds = (System.nanoTime() - started) / 1_000_000_000.0;

        int completed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tb_rider_idempotent WHERE status = 1", Integer.class);
        verify(dispatchService, times(UNIQUE_MESSAGES)).dispatch(any());
        assertEquals(UNIQUE_MESSAGES, completed);
        writeReport(elapsedSeconds, completed, 0);
    }

    private void writeReport(double elapsedSeconds, int completed,
                             int duplicateBusinessExecutions) throws Exception {
        Path directory = Path.of("target", "benchmark");
        Files.createDirectories(directory);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("runner", System.getenv().getOrDefault("RUNNER_NAME", "local"));
        report.put("uniqueMessages", UNIQUE_MESSAGES);
        report.put("deliveries", UNIQUE_MESSAGES * 2);
        report.put("completedBusinessExecutions", completed);
        report.put("duplicateBusinessExecutions", duplicateBusinessExecutions);
        report.put("elapsedSeconds", elapsedSeconds);
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(
                directory.resolve("dispatch-idempotency.json").toFile(), report);
        String markdown = """
                # 消费端幂等实测

                - 唯一消息：%d 条
                - 模拟投递：%d 次（每条重复投递 1 次）
                - 完成业务执行：%d 次
                - 重复业务执行：%d 次
                - 总耗时：%.3f 秒
                """.formatted(UNIQUE_MESSAGES, UNIQUE_MESSAGES * 2, completed,
                duplicateBusinessExecutions, elapsedSeconds);
        Files.writeString(directory.resolve("dispatch-idempotency.md"), markdown);
    }
}
