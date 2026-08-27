package com.shanyan.rider.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shanyan.common.dto.OrderCreatedEvent;
import com.shanyan.rider.RiderApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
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
class DispatchEventProcessorIT {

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
        clearInvocations(dispatchService);
    }

    @Test
    void duplicateMessageExecutesBusinessDispatchOnlyOnce() throws Exception {
        when(dispatchService.dispatch(any())).thenReturn(9001L);
        String payload = payload(1001L, 2001L);

        processor.accept(payload);
        processor.accept(payload);

        verify(dispatchService).dispatch(any());
        assertEquals(1, count("SELECT COUNT(*) FROM tb_rider_idempotent"));
        assertEquals(1, count("SELECT status FROM tb_rider_idempotent WHERE msg_id = '1001'"));
        assertEquals(9001L, jdbcTemplate.queryForObject(
                "SELECT rider_id FROM tb_rider_idempotent WHERE msg_id = '1001'", Long.class));
    }

    @Test
    void retriesPendingDispatchAndCompletesWhenRiderAppears() throws Exception {
        when(dispatchService.dispatch(any())).thenReturn(null);
        processor.accept(payload(1002L, 2002L));

        assertEquals(2, count("SELECT status FROM tb_rider_idempotent WHERE msg_id = '1002'"));
        assertEquals(1, count("SELECT retry_count FROM tb_rider_idempotent WHERE msg_id = '1002'"));

        jdbcTemplate.update("UPDATE tb_rider_idempotent SET next_retry_time = DATE_SUB(NOW(), INTERVAL 1 SECOND)");
        when(dispatchService.dispatch(any())).thenReturn(9002L);
        processor.retry("1002");

        assertEquals(1, count("SELECT status FROM tb_rider_idempotent WHERE msg_id = '1002'"));
        assertEquals(9002L, jdbcTemplate.queryForObject(
                "SELECT rider_id FROM tb_rider_idempotent WHERE msg_id = '1002'", Long.class));
    }

    private String payload(Long msgId, Long orderId) throws Exception {
        return objectMapper.writeValueAsString(new OrderCreatedEvent(
                msgId, orderId, 3001L, new BigDecimal("116.397"),
                new BigDecimal("39.908"), 1L));
    }

    private int count(String sql) {
        return jdbcTemplate.queryForObject(sql, Integer.class);
    }
}
