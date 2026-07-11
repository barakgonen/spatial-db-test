package com.aistracker.dbservice.query;

import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import com.aistracker.dbservice.persistence.TrackEntity;
import com.aistracker.dbservice.persistence.TrackRepository;
import com.aistracker.dbservice.redis.RedisTrackCache;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Redis serves the hot single-vessel lookup path (cache-aside, repopulated
 * from Postgres on miss); PostGIS is the durable source of truth and serves
 * every geospatial query directly, matching the doc's "Redis (Current
 * State) + PostGIS" split.
 */
@Service
public class DbTrackQueryService implements TrackQueryService {

    private final TrackRepository trackRepository;
    private final RedisTrackCache redisCache;

    public DbTrackQueryService(TrackRepository trackRepository, RedisTrackCache redisCache) {
        this.trackRepository = trackRepository;
        this.redisCache = redisCache;
    }

    @Override
    public List<Track> getAll() {
        return trackRepository.findAll().stream().map(TrackEntity::toTrack).toList();
    }

    @Override
    public Optional<Track> getById(String shipId) {
        Optional<Track> cached = redisCache.get(shipId);
        if (cached.isPresent()) {
            return cached;
        }
        return trackRepository.findById(shipId).map(TrackEntity::toTrack).map(track -> {
            redisCache.put(track);
            return track;
        });
    }

    @Override
    public List<Track> inArea(double minLat, double minLon, double maxLat, double maxLon) {
        return trackRepository.findInArea(minLat, minLon, maxLat, maxLon).stream().map(TrackEntity::toTrack).toList();
    }

    @Override
    public List<Track> inRadius(double lat, double lon, double radiusKm) {
        return trackRepository.findInRadius(lat, lon, radiusKm * 1000.0).stream().map(TrackEntity::toTrack).toList();
    }

    @Override
    public List<Track> nearest(double lat, double lon, int limit) {
        return trackRepository.findNearest(lat, lon, limit).stream().map(TrackEntity::toTrack).toList();
    }

    @Override
    public List<Track> inFieldOfView(double cameraLat, double cameraLon, double courseDeg, double halfAngleDeg, double maxRangeKm) {
        return trackRepository.findInFieldOfView(cameraLat, cameraLon, courseDeg, halfAngleDeg, maxRangeKm * 1000.0)
                .stream().map(TrackEntity::toTrack).toList();
    }

    @Override
    public List<Track> inRadarZone(double centerLat, double centerLon, double minRangeKm, double maxRangeKm) {
        return trackRepository.findInRadarZone(centerLat, centerLon, minRangeKm * 1000.0, maxRangeKm * 1000.0)
                .stream().map(TrackEntity::toTrack).toList();
    }
}
