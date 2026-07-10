package com.aistracker.dbservice.redis;

import com.aistracker.common.model.Track;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class RedisTrackCache {

    private static final String KEY_PREFIX = "track:";

    private final RedisTemplate<String, Track> redisTemplate;

    public RedisTrackCache(RedisTemplate<String, Track> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void put(Track track) {
        redisTemplate.opsForValue().set(KEY_PREFIX + track.getShipId(), track);
    }

    public Optional<Track> get(String shipId) {
        return Optional.ofNullable(redisTemplate.opsForValue().get(KEY_PREFIX + shipId));
    }
}
