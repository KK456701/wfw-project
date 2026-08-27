package com.shanyan.account.service.impl;

import com.shanyan.account.AccountApplication;
import com.shanyan.account.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(
        classes = AccountApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.discovery.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "seata.enabled=false",
                "shanyan.internal-secret=test-only-internal-secret",
                "SHANYAN_JWT_SECRET=test-only-jwt-secret-with-at-least-32-bytes",
                "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
                "logging.level.com.shanyan.account=ERROR"
        })
class AccountMySqlIT {

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.6")
            .withDatabaseName("shanyan_account")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    private AccountService accountService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void resetSchema() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS tb_account_idempotent");
        jdbcTemplate.execute("DROP TABLE IF EXISTS tb_account");
        jdbcTemplate.execute("""
                CREATE TABLE tb_account (
                  id BIGINT NOT NULL AUTO_INCREMENT,
                  user_id BIGINT NOT NULL,
                  username VARCHAR(50) NOT NULL,
                  password VARCHAR(100) NOT NULL,
                  role VARCHAR(20) NOT NULL DEFAULT 'USER',
                  balance DECIMAL(10,2) NOT NULL DEFAULT 0.00,
                  PRIMARY KEY (id),
                  UNIQUE KEY uk_user_id (user_id),
                  UNIQUE KEY uk_username (username)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbcTemplate.execute("""
                CREATE TABLE tb_account_idempotent (
                  biz_id VARCHAR(128) NOT NULL,
                  create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (biz_id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);
        jdbcTemplate.update("""
                INSERT INTO tb_account(user_id, username, password, role, balance)
                VALUES (?, ?, ?, ?, ?)
                """, 1001L, "integration-user", "test-hash", "USER", new BigDecimal("100.00"));
    }

    @Test
    void deductsOnlyOnceForDuplicateBusinessId() {
        assertTrue(accountService.deductBalance(1001L, new BigDecimal("10.00"), "order-1"));
        assertTrue(accountService.deductBalance(1001L, new BigDecimal("10.00"), "order-1"));

        BigDecimal balance = jdbcTemplate.queryForObject(
                "SELECT balance FROM tb_account WHERE user_id = 1001", BigDecimal.class);
        Integer records = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tb_account_idempotent WHERE biz_id = 'order-1'", Integer.class);

        assertEquals(0, new BigDecimal("90.00").compareTo(balance));
        assertEquals(1, records);
    }

    @Test
    void rollsBackIdempotencyRecordWhenBalanceIsInsufficient() {
        assertThrows(IllegalArgumentException.class,
                () -> accountService.deductBalance(1001L, new BigDecimal("200.00"), "order-2"));

        BigDecimal balance = jdbcTemplate.queryForObject(
                "SELECT balance FROM tb_account WHERE user_id = 1001", BigDecimal.class);
        Integer records = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tb_account_idempotent WHERE biz_id = 'order-2'", Integer.class);

        assertEquals(0, new BigDecimal("100.00").compareTo(balance));
        assertEquals(0, records);
    }

    @Test
    void deductsOnceWhenSameBusinessIdIsReplayedOneThousandTimes() throws Exception {
        int requests = 1_000;
        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>(requests);
        for (int index = 0; index < requests; index++) {
            futures.add(executor.submit(() -> {
                start.await();
                return accountService.deductBalance(
                        1001L, new BigDecimal("1.00"), "concurrent-order-1");
            }));
        }
        start.countDown();
        for (Future<Boolean> future : futures) {
            assertTrue(future.get(30, TimeUnit.SECONDS));
        }
        executor.shutdown();
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));

        BigDecimal balance = jdbcTemplate.queryForObject(
                "SELECT balance FROM tb_account WHERE user_id = 1001", BigDecimal.class);
        Integer records = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tb_account_idempotent WHERE biz_id = 'concurrent-order-1'",
                Integer.class);

        assertEquals(0, new BigDecimal("99.00").compareTo(balance));
        assertEquals(1, records);
    }
}
