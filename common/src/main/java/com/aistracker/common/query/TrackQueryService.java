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
}
