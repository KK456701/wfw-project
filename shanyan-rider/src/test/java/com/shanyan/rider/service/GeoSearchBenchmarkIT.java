package com.shanyan.rider.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    // Redis GEO quantizes coordinates; treat sub-metre boundary ties as equivalent.
    private static final double DISTANCE_TOLERANCE_KM = 0.001;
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
    private static HikariDataSource mysqlDataSource;
    private static RiderLocationService redisGeoService;

    @BeforeAll
    static void connect() {
        redisConnectionFactory = new LettuceConnectionFactory(
                REDIS.getHost(), REDIS.getMappedPort(REDIS_PORT));
        redisConnectionFactory.setShareNativeConnection(true);
        redisConnectionFactory.afterPropertiesSet();
        redisConnectionFactory.start();
        redisTemplate = new StringRedisTemplate(redisConnectionFactory);
        redisTemplate.afterPropertiesSet();

        mysqlDataSource = new HikariDataSource();
        mysqlDataSource.setJdbcUrl(MYSQL.getJdbcUrl());
        mysqlDataSource.setUsername(MYSQL.getUsername());
        mysqlDataSource.setPassword(MYSQL.getPassword());
        mysqlDataSource.setMaximumPoolSize(1);
        mysqlDataSource.setMinimumIdle(1);
        mysqlDataSource.setMaxLifetime(0);
        // Batch loading is outside the measurement window.
        mysqlDataSource.addDataSourceProperty("rewriteBatchedStatements", "true");
        jdbcTemplate = new JdbcTemplate(mysqlDataSource);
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
        if (redisConnectionFactory != null) {
            redisConnectionFactory.destroy();
        }
        if (mysqlDataSource != null) {
            mysqlDataSource.close();
        }
    }

    @Test
    void comparesRedisGeoWithPooledIndexedMySqlAtThreeScales() throws Exception {
        List<Map<String, Object>> summaries = new ArrayList<>();
        List<Map<String, Object>> rounds = new ArrayList<>();
        int seeded = 0;
        for (int scale : SCALES) {
            seed(seedInitialized(seeded), scale);
            seeded = scale;
            jdbcTemplate.execute("ANALYZE TABLE benchmark_rider_location");
            List<double[]> queryPoints = queryPoints();
            Map<String, Object> correctness = verifyResults(scale, queryPoints);
            System.out.printf(Locale.ROOT, "GEO scale=%,d result checks=%s%n", scale, correctness);
            Long connectionId = jdbcTemplate.queryForObject("SELECT CONNECTION_ID()", Long.class);

            List<Metric> redisMetrics = new ArrayList<>();
            List<Metric> mysqlMetrics = new ArrayList<>();
            for (int round = 1; round <= ROUNDS; round++) {
                warmUp(queryPoints);
                boolean redisFirst = round % 2 == 1;
                Metric redis;
                Metric mysql;
                if (redisFirst) {
                    redis = measureRedis(queryPoints);
                    mysql = measureMySql(queryPoints);
                } else {
                    mysql = measureMySql(queryPoints);
                    redis = measureRedis(queryPoints);
                }
                assertEquals(connectionId,
                        jdbcTemplate.queryForObject("SELECT CONNECTION_ID()", Long.class),
                        "The MySQL physical connection must be reused throughout measured rounds");
                redisMetrics.add(redis);
                mysqlMetrics.add(mysql);
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("scale", scale);
                detail.put("round", round);
                detail.put("executionOrder", redisFirst ? "redis,mysql" : "mysql,redis");
                detail.put("redis", redis);
                detail.put("mysql", mysql);
                rounds.add(detail);
                System.out.printf(Locale.ROOT,
                        "GEO scale=%,d round=%d Redis P95=%.3fms MySQL P95=%.3fms%n",
                        scale, round, redis.p95Millis(), mysql.p95Millis());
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
            summary.put("correctness", correctness);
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
        // Give both stores exactly the same six-decimal input coordinates.
        return new RiderPoint(id, Math.round(longitude * 1_000_000.0) / 1_000_000.0,
                Math.round(latitude * 1_000_000.0) / 1_000_000.0, id % 10 < 3);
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
            assertEquals(20, redisGeoService.getNearbyRiders(point[0], point[1], RADIUS_KM).size());
            assertEquals(20, queryMySql(point[0], point[1]).size());
        }
    }

    private Map<String, Object> verifyResults(int scale, List<double[]> points) {
        int exactTop20Matches = 0;
        double maxCutoffOverrunMetres = 0.0;
        for (double[] point : points) {
            List<String> redisIds = redisGeoService.getNearbyRiders(point[0], point[1], RADIUS_KM);
            List<String> mysqlIds = queryMySql(point[0], point[1]);
            String location = "scale=" + scale + " point=" + Arrays.toString(point);
            assertEquals(20, mysqlIds.size(), "Reference dataset must contain 20 online riders: " + location);
            assertEquals(mysqlIds.size(), redisIds.size(), "Result cardinality mismatch: " + location);
            assertEquals(redisIds.size(), new HashSet<>(redisIds).size(), "Duplicate rider IDs");
            if (new HashSet<>(redisIds).equals(new HashSet<>(mysqlIds))) {
                exactTop20Matches++;
            }
            double cutoff = distanceKm(point, riderPoint(Long.parseLong(mysqlIds.get(19))));
            double previousDistance = 0.0;
            for (String id : redisIds) {
                RiderPoint rider = riderPoint(Long.parseLong(id));
                assertTrue(rider.online(), "Offline rider returned: " + id);
                double distance = distanceKm(point, rider);
                assertTrue(distance <= RADIUS_KM + DISTANCE_TOLERANCE_KM,
                        "Rider outside search radius: " + id);
                assertTrue(distance <= cutoff + DISTANCE_TOLERANCE_KM,
                        "Redis result is not in the nearest 20 within 1m tolerance: " + location);
                assertTrue(distance + DISTANCE_TOLERANCE_KM >= previousDistance,
                        "Riders are not ordered by distance: " + location);
                previousDistance = distance;
                maxCutoffOverrunMetres = Math.max(maxCutoffOverrunMetres, (distance - cutoff) * 1_000.0);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("queryPointsChecked", points.size());
        result.put("exactTop20SetMatches", exactTop20Matches);
        result.put("top20MatchesWithin1Metre", points.size());
        result.put("maxCutoffOverrunMetres", maxCutoffOverrunMetres);
        return result;
    }

    private double distanceKm(double[] point, RiderPoint rider) {
        double latitudeDelta = Math.toRadians(rider.latitude() - point[1]);
        double longitudeDelta = Math.toRadians(rider.longitude() - point[0]);
        double haversine = Math.pow(Math.sin(latitudeDelta / 2), 2)
                + Math.cos(Math.toRadians(point[1])) * Math.cos(Math.toRadians(rider.latitude()))
                * Math.pow(Math.sin(longitudeDelta / 2), 2);
        return 2 * 6371 * Math.asin(Math.sqrt(Math.min(1, Math.max(0, haversine))));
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
            assertEquals(20, result.size());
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
                  SELECT id, 6371 * ACOS(GREATEST(-1.0, LEAST(1.0,
                    COS(RADIANS(?)) * COS(RADIANS(latitude))
                    * COS(RADIANS(longitude) - RADIANS(?))
                    + SIN(RADIANS(?)) * SIN(RADIANS(latitude))))) AS distance
                  FROM benchmark_rider_location
                  WHERE online = 1
                    AND latitude BETWEEN ? AND ?
                    AND longitude BETWEEN ? AND ?
                ) candidates
                WHERE distance <= ?
                ORDER BY distance ASC, id ASC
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
        report.put("benchmarkVersion", 2);
        report.put("generatedAt", Instant.now().toString());
        report.put("commit", System.getenv().getOrDefault("GITHUB_SHA", "local-uncommitted"));
        report.put("runId", System.getenv().getOrDefault("GITHUB_RUN_ID", "local"));
        report.put("runner", System.getenv().getOrDefault("RUNNER_NAME", "local"));
        report.put("jdk", System.getProperty("java.version"));
        report.put("mysqlImage", "mysql:8.4.6");
        report.put("redisImage", "redis:7.4.5-alpine");
        report.put("dataGenerator", "fixed riderPoint formula, six-decimal input coordinates");
        report.put("distinctQueryPoints", queryPoints().size());
        report.put("concurrency", 1);
        report.put("mysqlConnectionMode", "HikariCP, maximumPoolSize=1, same physical connection verified");
        report.put("redisConnectionMode", "Lettuce shared native connection");
        report.put("redisCandidatePolicy", "100,200,400,... until 20 online riders or radius exhausted; all reads timed");
        report.put("distanceToleranceMetres", DISTANCE_TOLERANCE_KM * 1_000);
        report.put("baseline", "indexed bounding box + spherical law of cosines");
        report.put("warmupScope", "per implementation, per round, per scale");
        report.put("warmupQueries", WARMUP_QUERIES);
        report.put("measuredQueriesPerRound", MEASURED_QUERIES);
        report.put("rounds", ROUNDS);
        report.put("summaries", summaries);
        report.put("roundDetails", rounds);
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(
                directory.resolve("geo-search.json").toFile(), report);

        StringBuilder markdown = new StringBuilder("""
                # Redis GEO 与 MySQL 距离查询实测

                基准版本 2：MySQL 使用 HikariCP 单连接池，Redis 使用 Lettuce 共享连接；不包含首次建连与数据装载。
                每档每轮各预热 100 次、正式查询 1000 次，运行 3 轮交替测试顺序并取各指标中位数。
                并发度为 1；QPS 仅代表顺序查询观测值，不是系统最大吞吐量。
                在线骑手比例 30%，半径 3km，返回最近 20 名。计时前逐点验证数量、在线状态、半径和 Top20（1m 量化容差）。

                | 骑手规模 | Redis P95(ms) | MySQL P95(ms) | P95变化 | Redis QPS | MySQL QPS |
                | ---: | ---: | ---: | ---: | ---: | ---: |
                """);
        for (Map<String, Object> summary : summaries) {
            Metric redis = (Metric) summary.get("redis");
            Metric mysql = (Metric) summary.get("mysql");
            markdown.append(String.format(Locale.ROOT, "| %,d | %.3f | %.3f | %.2f%% | %.1f | %.1f |%n",
                    summary.get("scale"), redis.p95Millis(), mysql.p95Millis(),
                    summary.get("p95ReductionPercent"), redis.throughputQueriesPerSecond(),
                    mysql.throughputQueriesPerSecond()));
        }
        markdown.append("\n负的 P95变化表示 Redis 更慢；不筛除不利结果。精确 ID 集合一致数与 1m 容差检查详见 JSON。\n");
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
