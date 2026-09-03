package com.shanyan.rider.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.time.Duration;

/**
 * 基于 Redis GEO 的骑手位置索引与在线心跳过滤。
 */
@Slf4j
@Service
public class RiderLocationService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    // 存放在 Redis 里的统一 GEO 键名
    private static final String RIDER_GEO_KEY = "shanyan:rider:location";
    private static final String RIDER_ONLINE_PREFIX = "shanyan:rider:online:";
    private static final Duration ONLINE_TTL = Duration.ofSeconds(10);
    private static final int INITIAL_CANDIDATE_LIMIT = 100;
    private static final int RESULT_LIMIT = 20;

    /**
     * 1. 骑手 APP 每几秒就在后台上报一次 GPS 最新坐标
     * @param riderId     骑手ID
     * @param longitude   经度
     * @param latitude    纬度
     */
    public void uploadLocation(Long riderId, double longitude, double latitude) {
        if (riderId == null) {
            throw new IllegalArgumentException("骑手 ID 不能为空");
        }
        if (longitude < -180 || longitude > 180 || latitude < -90 || latitude > 90) {
            throw new IllegalArgumentException("经纬度超出合法范围");
        }
        // 底层执行 Redis 命令: GEOADD shanyan:rider:location <longitude> <latitude> <riderId>
        stringRedisTemplate.opsForGeo().add(RIDER_GEO_KEY, new Point(longitude, latitude), riderId.toString());
        stringRedisTemplate.opsForValue().set(
                RIDER_ONLINE_PREFIX + riderId, "1", ONLINE_TTL);
        log.debug("骑手 [{}] 在线, 当前坐标: [经度:{}, 纬度:{}] 成功写入 Redis GEO。", riderId, longitude, latitude);
    }

    /**
     * 2. 当发单业务完成后，MQ 调度系统调用此方法，立刻查出发件人几公里内的骑手是谁
     * @param userLng     发件人经度
     * @param userLat     发件人纬度
     * @param distanceKm  搜索半径(公里，例如3公里)
     * @return 按距离排序的附近在线骑手 ID，是否空闲由后续数据库 CAS 判断
     */
    public List<String> getNearbyRiders(double userLng, double userLat, double distanceKm) {
        log.debug("派单系统开始扫描发件人 [{}, {}] 周边 {} 公里内的空闲骑手...", userLng, userLat, distanceKm);

        // 初始化搜索的圆心与半径 (km)
        Circle circle = new Circle(new Point(userLng, userLat), 
                new Distance(distanceKm, RedisGeoCommands.DistanceUnit.KILOMETERS));

        int candidateLimit = INITIAL_CANDIDATE_LIMIT;
        while (true) {
            RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
                    .includeDistance()
                    .sortAscending()
                    .limit(candidateLimit);
            GeoResults<RedisGeoCommands.GeoLocation<String>> results =
                    stringRedisTemplate.opsForGeo().radius(RIDER_GEO_KEY, circle, args);

            List<String> nearbyRiders = new ArrayList<>();
            if (results == null || results.getContent().isEmpty()) {
                log.warn("客户当前周边 {} km 内暂无在线的骑手", distanceKm);
                return nearbyRiders;
            }
            List<GeoResult<RedisGeoCommands.GeoLocation<String>>> candidates = results.getContent();
            List<String> heartbeatKeys = candidates.stream()
                    .map(result -> RIDER_ONLINE_PREFIX + result.getContent().getName())
                    .toList();
            List<String> heartbeats = stringRedisTemplate.opsForValue().multiGet(heartbeatKeys);
            for (int index = 0; index < candidates.size(); index++) {
                if (heartbeats == null || heartbeats.get(index) == null) {
                    continue;
                }
                GeoResult<RedisGeoCommands.GeoLocation<String>> result = candidates.get(index);
                String riderId = result.getContent().getName();
                double dist = result.getDistance().getValue(); // 查询到的距离
                log.debug(">> 匹配成功: 骑手ID [{}], 距离发件人直线距离仅为 {} km", riderId, String.format("%.2f", dist));
                nearbyRiders.add(riderId);
                if (nearbyRiders.size() == RESULT_LIMIT) {
                    return nearbyRiders;
                }
            }

            if (candidates.size() < candidateLimit || candidateLimit == Integer.MAX_VALUE) {
                return nearbyRiders;
            }
            // 在线骑手不足时扩大候选数量，不扩大业务搜索半径。
            // 每轮重新过滤有序候选，避免重复 ID，也不沿用已过期的心跳结果。
            candidateLimit = (int) Math.min((long) candidateLimit * 2, Integer.MAX_VALUE);
        }
    }
}
