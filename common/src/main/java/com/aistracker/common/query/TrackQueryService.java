package com.aistracker.common.query;

import com.aistracker.common.model.Track;

import java.util.List;
import java.util.Optional;

/**
 * Storage-agnostic query contract. Implemented independently by db-service
 * (PostGIS-backed) and memory-service (in-memory grid index) so both
 * architectures serve identical results through {@link com.aistracker.common.web.AbstractTrackController}.
 */
public interface TrackQueryService {

    List<Track> getAll();

    Optional<Track> getById(String shipId);

    List<Track> inArea(double minLat, double minLon, double maxLat, double maxLon);

    List<Track> inRadius(double lat, double lon, double radiusKm);

    List<Track> nearest(double lat, double lon, int limit);

    /**
     * Targets within a camera's field of view: inside {@code maxRangeKm} of
     * (cameraLat, cameraLon), and whose bearing from the camera falls within
     * {@code halfAngleDeg} of {@code courseDeg} (wrapping through 0/360 -
     * e.g. course=0, halfAngleDeg=15 matches bearings in [345, 360) u [0, 15]).
     */
    List<Track> inFieldOfView(double cameraLat, double cameraLon, double courseDeg, double halfAngleDeg, double maxRangeKm);

    /**
     * Targets within a radar's coverage annulus: between {@code minRangeKm}
     * (the near-field blind zone, 0 for none) and {@code maxRangeKm} of
     * (centerLat, centerLon), in every direction (no angle restriction).
     */
    List<Track> inRadarZone(double centerLat, double centerLon, double minRangeKm, double maxRangeKm);
}
