package com.shanyan.account.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@SpringBootTest(
        classes = AccountApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.discovery.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "seata.enabled=false",
                "shanyan.internal-secret=test-only-internal-secret-with-32-bytes",
                "SHANYAN_JWT_SECRET=test-only-jwt-secret-with-at-least-32-bytes",
                "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
                "logging.level.com.shanyan.account=ERROR"
        })
class AccountIdempotencyBenchmarkIT {

    private static final int REQUESTS = 1_000;
    private static final int CONCURRENCY = 32;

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

    @Autowired
    private ObjectMapper objectMapper;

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
                VALUES (1001, 'benchmark', 'test-hash', 'USER', 100.00)
                """);
    }

    @Test
    void sameBusinessIdChangesBalanceOnlyOnce() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENCY);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>(REQUESTS);
        for (int index = 0; index < REQUESTS; index++) {
            futures.add(executor.submit(() -> {
                start.await();
                return accountService.deductBalance(
                        1001L, new BigDecimal("1.00"), "benchmark-order-1");
            }));
        }
        long started = System.nanoTime();
        start.countDown();
        for (Future<Boolean> future : futures) {
            assertTrue(future.get(30, TimeUnit.SECONDS));
        }
        executor.shutdown();
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
        double elapsedSeconds = (System.nanoTime() - started) / 1_000_000_000.0;

        BigDecimal balance = jdbcTemplate.queryForObject(
                "SELECT balance FROM tb_account WHERE user_id = 1001", BigDecimal.class);
        int idempotentRecords = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tb_account_idempotent", Integer.class);
        int balanceMutations = new BigDecimal("99.00").compareTo(balance) == 0 ? 1 : -1;

        assertEquals(1, balanceMutations);
        assertEquals(1, idempotentRecords);
        writeReport(elapsedSeconds, balance, balanceMutations, 0);
    }

    private void writeReport(double elapsedSeconds, BigDecimal finalBalance,
                             int balanceMutations, int duplicateDeductions) throws Exception {
        Path directory = Path.of("target", "benchmark");
        Files.createDirectories(directory);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("runner", System.getenv().getOrDefault("RUNNER_NAME", "local"));
        report.put("requests", REQUESTS);
        report.put("concurrency", CONCURRENCY);
        report.put("balanceMutations", balanceMutations);
        report.put("duplicateDeductions", duplicateDeductions);
        report.put("finalBalance", finalBalance);
        report.put("elapsedSeconds", elapsedSeconds);
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(
                directory.resolve("account-idempotency.json").toFile(), report);
        String markdown = """
                # 扣款幂等实测

                - 并发度：%d
                - 同一业务号重放：%d 次
                - 余额实际扣减：%d 次
                - 重复扣款：%d 次
                - 最终余额：%s
                - 总耗时：%.3f 秒
                """.formatted(CONCURRENCY, REQUESTS, balanceMutations,
                duplicateDeductions, finalBalance, elapsedSeconds);
        Files.writeString(directory.resolve("account-idempotency.md"), markdown);
    }
}
