package com.shanyan.rider.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;

@Testcontainers
class GeoSearchBenchmarkIT {

    private static final int REDIS_PORT = 6379;
    private static final int[] SCALES = {10_000, 100_000, 500_000};
    private static final int WARMUP_QUERIES = 100;
    private static final int MEASURED_QUERIES = 1_000;
    private static final int ROUNDS = 3;
    private static final double CENTER_LNG = 116.397;
    private static final double CENTER_LAT = 39.908;
    private static final double RADIUS_KM = 3.0;
    private static final String GEO_KEY = "shanyan:rider:location";
    private static final String ONLINE_PREFIX = "shanyan:rider:online:";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.6")
            .withDatabaseName("shanyan_rider_benchmark")
            .withUsername("test")
            .withPassword("test");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7.4.5-alpine"))
            .withExposedPorts(REDIS_PORT);

    private static LettuceConnectionFactory redisConnectionFactory;
    private static StringRedisTemplate redisTemplate;
    private static JdbcTemplate jdbcTemplate;
    private static RiderLocationService redisGeoService;

    @BeforeAll
    static void connect() {
        redisConnectionFactory = new LettuceConnectionFactory(
                REDIS.getHost(), REDIS.getMappedPort(REDIS_PORT));
        redisConnectionFactory.afterPropertiesSet();
        redisConnectionFactory.start();
        redisTemplate = new StringRedisTemplate(redisConnectionFactory);
        redisTemplate.afterPropertiesSet();

        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("com.mysql.cj.jdbc.Driver");
        dataSource.setUrl(MYSQL.getJdbcUrl());
        dataSource.setUsername(MYSQL.getUsername());
        dataSource.setPassword(MYSQL.getPassword());
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("""
                CREATE TABLE benchmark_rider_location (
                  id BIGINT NOT NULL,
                  longitude DECIMAL(9,6) NOT NULL,
                  latitude DECIMAL(8,6) NOT NULL,
                  online TINYINT NOT NULL,
                  PRIMARY KEY (id),
                  KEY idx_online_lat_lng (online, latitude, longitude)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                """);

        redisGeoService = new RiderLocationService();
        ReflectionTestUtils.setField(redisGeoService, "stringRedisTemplate", redisTemplate);
    }

    @AfterAll
    static void disconnect() {
        redisConnectionFactory.destroy();
    }

    @Test
    void comparesRedisGeoWithIndexedMySqlHaversineAtThreeScales() throws Exception {
        List<Map<String, Object>> summaries = new ArrayList<>();
        List<Map<String, Object>> rounds = new ArrayList<>();
        int seeded = 0;
        for (int scale : SCALES) {
            seed(seedInitialized(seeded), scale);
            seeded = scale;
            List<double[]> queryPoints = queryPoints();
            warmUp(queryPoints);

            List<Metric> redisMetrics = new ArrayList<>();
            List<Metric> mysqlMetrics = new ArrayList<>();
            for (int round = 1; round <= ROUNDS; round++) {
                Metric redis = measureRedis(queryPoints);
                Metric mysql = measureMySql(queryPoints);
                redisMetrics.add(redis);
                mysqlMetrics.add(mysql);
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("scale", scale);
                detail.put("round", round);
                detail.put("redis", redis);
                detail.put("mysql", mysql);
                rounds.add(detail);
            }
            Metric redisMedian = medianRound(redisMetrics);
            Metric mysqlMedian = medianRound(mysqlMetrics);
            double p95Reduction = (mysqlMedian.p95Millis() - redisMedian.p95Millis())
                    / mysqlMedian.p95Millis() * 100.0;
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("scale", scale);
            summary.put("onlineRatio", 0.30);
            summary.put("radiusKm", RADIUS_KM);
            summary.put("queriesPerRound", MEASURED_QUERIES);
            summary.put("redis", redisMedian);
            summary.put("mysql", mysqlMedian);
            summary.put("p95ReductionPercent", p95Reduction);
            summaries.add(summary);
        }
        writeReport(summaries, rounds);
    }

    private int seedInitialized(int currentScale) {
        if (currentScale == 0) {
            try (RedisConnection connection = redisConnectionFactory.getConnection()) {
                connection.serverCommands().flushDb();
            }
            jdbcTemplate.update("TRUNCATE TABLE benchmark_rider_location");
        }
        return currentScale + 1;
    }

    private void seed(int firstId, int lastId) {
        int batchSize = 5_000;
        for (int first = firstId; first <= lastId; first += batchSize) {
            int last = Math.min(lastId, first + batchSize - 1);
            List<Object[]> mysqlRows = new ArrayList<>(last - first + 1);
            List<RiderPoint> redisRows = new ArrayList<>(last - first + 1);
            for (int id = first; id <= last; id++) {
                RiderPoint point = riderPoint(id);
                mysqlRows.add(new Object[]{point.id(), point.longitude(), point.latitude(),
                        point.online() ? 1 : 0});
                redisRows.add(point);
            }
            jdbcTemplate.batchUpdate("""
                    INSERT INTO benchmark_rider_location(id, longitude, latitude, online)
                    VALUES (?, ?, ?, ?)
                    """, mysqlRows);
            redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                byte[] geoKey = GEO_KEY.getBytes(StandardCharsets.UTF_8);
                byte[] onlineValue = "1".getBytes(StandardCharsets.UTF_8);
                for (RiderPoint point : redisRows) {
                    byte[] member = String.valueOf(point.id()).getBytes(StandardCharsets.UTF_8);
                    connection.geoCommands().geoAdd(
                            geoKey, new Point(point.longitude(), point.latitude()), member);
                    if (point.online()) {
                        byte[] heartbeatKey = (ONLINE_PREFIX + point.id())
                                .getBytes(StandardCharsets.UTF_8);
                        connection.stringCommands().setEx(heartbeatKey, 3_600, onlineValue);
                    }
                }
                return null;
            });
        }
    }

    private RiderPoint riderPoint(long id) {
        double angle = Math.toRadians((id * 137.508) % 360.0);
        double normalized = Math.floorMod(id * 2_654_435_761L, 100_000) / 100_000.0;
        double radiusDegrees = Math.sqrt(normalized) * 0.15;
        double latitude = CENTER_LAT + Math.sin(angle) * radiusDegrees;
        double longitude = CENTER_LNG + Math.cos(angle) * radiusDegrees
                / Math.cos(Math.toRadians(CENTER_LAT));
        return new RiderPoint(id, longitude, latitude, id % 10 < 3);
    }

    private List<double[]> queryPoints() {
        List<double[]> points = new ArrayList<>(100);
        for (int index = 0; index < 100; index++) {
            double offset = (index % 10 - 4.5) * 0.003;
            double other = (index / 10 - 4.5) * 0.003;
            points.add(new double[]{CENTER_LNG + offset, CENTER_LAT + other});
        }
        return points;
    }

    private void warmUp(List<double[]> points) {
        for (int index = 0; index < WARMUP_QUERIES; index++) {
            double[] point = points.get(index % points.size());
            assertFalse(redisGeoService.getNearbyRiders(point[0], point[1], RADIUS_KM).isEmpty());
            assertFalse(queryMySql(point[0], point[1]).isEmpty());
        }
    }

    private Metric measureRedis(List<double[]> points) {
        return measure(points, point -> redisGeoService.getNearbyRiders(
                point[0], point[1], RADIUS_KM));
    }

    private Metric measureMySql(List<double[]> points) {
        return measure(points, point -> queryMySql(point[0], point[1]));
    }

    private Metric measure(List<double[]> points, Search search) {
        long[] latencies = new long[MEASURED_QUERIES];
        long totalStarted = System.nanoTime();
        for (int index = 0; index < MEASURED_QUERIES; index++) {
            double[] point = points.get(index % points.size());
            long started = System.nanoTime();
            List<String> result = search.execute(point);
            latencies[index] = System.nanoTime() - started;
            assertFalse(result.isEmpty());
        }
        long totalNanos = System.nanoTime() - totalStarted;
        Arrays.sort(latencies);
        return new Metric(
                percentileMillis(latencies, 0.50),
                percentileMillis(latencies, 0.95),
                percentileMillis(latencies, 0.99),
                MEASURED_QUERIES / (totalNanos / 1_000_000_000.0));
    }

    private List<String> queryMySql(double longitude, double latitude) {
        double latitudeDelta = RADIUS_KM / 111.32;
        double longitudeDelta = RADIUS_KM
                / (111.32 * Math.cos(Math.toRadians(latitude)));
        return jdbcTemplate.query("""
                SELECT id FROM (
                  SELECT id, 6371 * ACOS(LEAST(1.0,
                    COS(RADIANS(?)) * COS(RADIANS(latitude))
                    * COS(RADIANS(longitude) - RADIANS(?))
                    + SIN(RADIANS(?)) * SIN(RADIANS(latitude)))) AS distance
                  FROM benchmark_rider_location
                  WHERE online = 1
                    AND latitude BETWEEN ? AND ?
                    AND longitude BETWEEN ? AND ?
                ) candidates
                WHERE distance <= ?
                ORDER BY distance ASC
                LIMIT 20
                """, (resultSet, rowNumber) -> String.valueOf(resultSet.getLong("id")),
                latitude, longitude, latitude,
                latitude - latitudeDelta, latitude + latitudeDelta,
                longitude - longitudeDelta, longitude + longitudeDelta,
                RADIUS_KM);
    }

    private double percentileMillis(long[] sorted, double percentile) {
        int index = Math.min(sorted.length - 1,
                Math.max(0, (int) Math.ceil(sorted.length * percentile) - 1));
        return sorted[index] / 1_000_000.0;
    }

    private Metric medianRound(List<Metric> metrics) {
        return new Metric(
                median(metrics, Metric::p50Millis),
                median(metrics, Metric::p95Millis),
                median(metrics, Metric::p99Millis),
                median(metrics, Metric::throughputQueriesPerSecond));
    }

    private double median(List<Metric> metrics, MetricValue value) {
        return metrics.stream().map(value::get).sorted(Comparator.naturalOrder())
                .toList().get(metrics.size() / 2);
    }

    private void writeReport(List<Map<String, Object>> summaries,
                             List<Map<String, Object>> rounds) throws Exception {
        Path directory = Path.of("target", "benchmark");
        Files.createDirectories(directory);
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("runner", System.getenv().getOrDefault("RUNNER_NAME", "local"));
        report.put("warmupQueries", WARMUP_QUERIES);
        report.put("measuredQueriesPerRound", MEASURED_QUERIES);
        report.put("rounds", ROUNDS);
        report.put("summaries", summaries);
        report.put("roundDetails", rounds);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(
                directory.resolve("geo-search.json").toFile(), report);

        StringBuilder markdown = new StringBuilder("""
                # Redis GEO 与 MySQL 距离查询实测

                每档 100 次预热、1000 次正式查询，运行 3 轮并取中位数；在线骑手比例 30%，搜索半径 3km，返回最近 20 名骑手。

                | 骑手规模 | Redis P95(ms) | MySQL P95(ms) | P95变化 | Redis QPS | MySQL QPS |
                | ---: | ---: | ---: | ---: | ---: | ---: |
                """);
        for (Map<String, Object> summary : summaries) {
            Metric redis = (Metric) summary.get("redis");
            Metric mysql = (Metric) summary.get("mysql");
            markdown.append(String.format("| %,d | %.3f | %.3f | %.2f%% | %.1f | %.1f |%n",
                    summary.get("scale"), redis.p95Millis(), mysql.p95Millis(),
                    summary.get("p95ReductionPercent"), redis.throughputQueriesPerSecond(),
                    mysql.throughputQueriesPerSecond()));
        }
        Files.writeString(directory.resolve("geo-search.md"), markdown.toString());
    }

    private record RiderPoint(long id, double longitude, double latitude, boolean online) {
    }

    private record Metric(double p50Millis, double p95Millis, double p99Millis,
                          double throughputQueriesPerSecond) {
    }

    @FunctionalInterface
    private interface Search {
        List<String> execute(double[] point);
    }

    @FunctionalInterface
    private interface MetricValue {
        double get(Metric metric);
    }
}
