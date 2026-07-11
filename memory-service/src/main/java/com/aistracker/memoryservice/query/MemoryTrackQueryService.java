package com.aistracker.memoryservice.query;

import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import com.aistracker.memoryservice.geo.GridSpatialIndex;
import com.aistracker.memoryservice.store.TrackStore;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
public class MemoryTrackQueryService implements TrackQueryService {

    private final TrackStore store;
    private final GridSpatialIndex index;

    public MemoryTrackQueryService(TrackStore store, GridSpatialIndex index) {
        this.store = store;
        this.index = index;
    }

    @Override
    public List<Track> getAll() {
        return store.getAll();
    }

    @Override
    public Optional<Track> getById(String shipId) {
        return store.getById(shipId);
    }

    @Override
    public List<Track> inArea(double minLat, double minLon, double maxLat, double maxLon) {
        Set<String> candidates = index.shipIdsInArea(minLat, minLon, maxLat, maxLon);
        return candidates.stream()
                .map(store::getById)
                .flatMap(Optional::stream)
                .filter(t -> t.getLatitude() >= minLat && t.getLatitude() <= maxLat
                        && t.getLongitude() >= minLon && t.getLongitude() <= maxLon)
                .toList();
    }

    @Override
    public List<Track> inRadius(double lat, double lon, double radiusKm) {
        Set<String> candidates = index.shipIdsNear(lat, lon, radiusKm);
        return candidates.stream()
                .map(store::getById)
                .flatMap(Optional::stream)
                .filter(t -> GridSpatialIndex.distanceKm(lat, lon, t.getLatitude(), t.getLongitude()) <= radiusKm)
                .sorted(Comparator.comparingDouble(t -> GridSpatialIndex.distanceKm(lat, lon, t.getLatitude(), t.getLongitude())))
                .toList();
    }

    @Override
    public List<Track> nearest(double lat, double lon, int limit) {
        Set<String> candidates = index.shipIdsExpandingUntil(lat, lon, limit);
        return candidates.stream()
                .map(store::getById)
                .flatMap(Optional::stream)
                .sorted(Comparator.comparingDouble(t -> GridSpatialIndex.distanceKm(lat, lon, t.getLatitude(), t.getLongitude())))
                .limit(limit)
                .toList();
    }

    @Override
    public List<Track> inFieldOfView(double cameraLat, double cameraLon, double courseDeg, double halfAngleDeg, double maxRangeKm) {
        Set<String> candidates = index.shipIdsNear(cameraLat, cameraLon, maxRangeKm);
        return candidates.stream()
                .map(store::getById)
                .flatMap(Optional::stream)
                .filter(t -> GridSpatialIndex.distanceKm(cameraLat, cameraLon, t.getLatitude(), t.getLongitude()) <= maxRangeKm)
                .filter(t -> GridSpatialIndex.isWithinCone(
                        GridSpatialIndex.bearingDeg(cameraLat, cameraLon, t.getLatitude(), t.getLongitude()), courseDeg, halfAngleDeg))
                .sorted(Comparator.comparingDouble(t -> GridSpatialIndex.distanceKm(cameraLat, cameraLon, t.getLatitude(), t.getLongitude())))
                .toList();
    }

    @Override
    public List<Track> inRadarZone(double centerLat, double centerLon, double minRangeKm, double maxRangeKm) {
        Set<String> candidates = index.shipIdsNear(centerLat, centerLon, maxRangeKm);
        return candidates.stream()
                .map(store::getById)
                .flatMap(Optional::stream)
                .filter(t -> {
                    double d = GridSpatialIndex.distanceKm(centerLat, centerLon, t.getLatitude(), t.getLongitude());
                    return d >= minRangeKm && d <= maxRangeKm;
                })
                .sorted(Comparator.comparingDouble(t -> GridSpatialIndex.distanceKm(centerLat, centerLon, t.getLatitude(), t.getLongitude())))
                .toList();
    }
}
