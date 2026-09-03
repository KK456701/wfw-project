package com.shanyan.rider.service;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class RedisRiderLocationIT {

    private static final int REDIS_PORT = 6379;

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7.4.5-alpine"))
            .withExposedPorts(REDIS_PORT);

    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate redisTemplate;

    private RiderLocationService service;

    @BeforeAll
    static void connect() {
        connectionFactory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(REDIS_PORT));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();

        redisTemplate = new StringRedisTemplate();
        redisTemplate.setConnectionFactory(connectionFactory);
        redisTemplate.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @BeforeEach
    void resetRedis() {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            connection.serverCommands().flushDb();
        }
        service = new RiderLocationService();
        ReflectionTestUtils.setField(service, "stringRedisTemplate", redisTemplate);
    }

    @Test
    void storesGeoLocationAndOnlineHeartbeatWithTtl() {
        service.uploadLocation(9001L, 116.397, 39.908);

        assertEquals(List.of("9001"), service.getNearbyRiders(116.397, 39.908, 1.0));
        Long ttl = redisTemplate.getExpire("shanyan:rider:online:9001", TimeUnit.SECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 10);
    }

    @Test
    void excludesRiderWithoutOnlineHeartbeat() {
        service.uploadLocation(9001L, 116.397, 39.908);
        redisTemplate.delete("shanyan:rider:online:9001");

        assertFalse(service.getNearbyRiders(116.397, 39.908, 1.0).contains("9001"));
    }

    @Test
    void expandsCandidatesWhenNearestHundredContainOnlyTenOnlineRiders() {
        seedRiders(220, id -> id % 10 == 0);

        List<String> expected = IntStream.rangeClosed(1, 20)
                .mapToObj(index -> String.valueOf(index * 10)).toList();
        assertEquals(expected, service.getNearbyRiders(116.397, 39.908, 3.0));
    }

    @Test
    void expandsMoreThanOnceWhenNearestCandidatesAreAllOffline() {
        seedRiders(320, id -> id > 300);

        List<String> expected = IntStream.rangeClosed(301, 320)
                .mapToObj(String::valueOf).toList();
        assertEquals(expected, service.getNearbyRiders(116.397, 39.908, 3.0));
    }

    @Test
    void returnsAvailableRidersWhenRadiusIsExhaustedBeforeTwentyAreFound() {
        seedRiders(250, id -> id == 1 || id == 250);

        assertEquals(List.of("1", "250"), service.getNearbyRiders(116.397, 39.908, 3.0));
    }

    @Test
    void stopsAtExhaustedRadiusWhenExactlyHundredRidersAreOffline() {
        seedRiders(100, id -> false);

        assertEquals(List.of(), service.getNearbyRiders(116.397, 39.908, 3.0));
    }

    private void seedRiders(int count, IntPredicate online) {
        for (int id = 1; id <= count; id++) {
            redisTemplate.opsForGeo().add("shanyan:rider:location",
                    new Point(116.397 + id * 0.00005, 39.908), String.valueOf(id));
            if (online.test(id)) {
                redisTemplate.opsForValue().set("shanyan:rider:online:" + id,
                        "1", Duration.ofMinutes(1));
            }
        }
    }
}
