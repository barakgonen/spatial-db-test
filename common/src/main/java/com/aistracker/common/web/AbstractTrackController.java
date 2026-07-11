package com.aistracker.common.web;

import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.function.Supplier;

/**
 * Defines the REST surface both architectures must expose identically.
 * Concrete subclasses (db-service, memory-service) only need to supply a
 * {@link TrackQueryService}; the endpoints, timing, and response shapes are
 * shared here so the two implementations can never drift apart.
 */
@RequestMapping("/tracks")
public abstract class AbstractTrackController {

    @Autowired
    private MeterRegistry meterRegistry;

    protected abstract TrackQueryService queryService();

    @GetMapping
    public List<Track> getAll() {
        return timed("tracks.getAll", () -> queryService().getAll());
    }

    @GetMapping("/{shipId}")
    public ResponseEntity<Track> getById(@PathVariable String shipId) {
        return timed("tracks.getById", () -> queryService().getById(shipId))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/in-area")
    public List<Track> inArea(@RequestParam double minLat,
                               @RequestParam double minLon,
                               @RequestParam double maxLat,
                               @RequestParam double maxLon) {
        return timed("tracks.inArea", () -> queryService().inArea(minLat, minLon, maxLat, maxLon));
    }

    @GetMapping("/in-radius")
    public List<Track> inRadius(@RequestParam double lat,
                                 @RequestParam double lon,
                                 @RequestParam double radiusKm) {
        return timed("tracks.inRadius", () -> queryService().inRadius(lat, lon, radiusKm));
    }

    @GetMapping("/nearest")
    public List<Track> nearest(@RequestParam double lat,
                                @RequestParam double lon,
                                @RequestParam(defaultValue = "10") int limit) {
        return timed("tracks.nearest", () -> queryService().nearest(lat, lon, limit));
    }

    @GetMapping("/in-fov")
    public List<Track> inFieldOfView(@RequestParam double cameraLat,
                                      @RequestParam double cameraLon,
                                      @RequestParam double courseDeg,
                                      @RequestParam(defaultValue = "15") double halfAngleDeg,
                                      @RequestParam(defaultValue = "200") double maxRangeKm) {
        return timed("tracks.inFieldOfView",
                () -> queryService().inFieldOfView(cameraLat, cameraLon, courseDeg, halfAngleDeg, maxRangeKm));
    }

    @GetMapping("/in-radar-zone")
    public List<Track> inRadarZone(@RequestParam double centerLat,
                                    @RequestParam double centerLon,
                                    @RequestParam(defaultValue = "0") double minRangeKm,
                                    @RequestParam double maxRangeKm) {
        return timed("tracks.inRadarZone",
                () -> queryService().inRadarZone(centerLat, centerLon, minRangeKm, maxRangeKm));
    }

    private <T> T timed(String metricName, Supplier<T> supplier) {
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            return supplier.get();
        } finally {
            sample.stop(meterRegistry.timer(metricName));
            // Counter (not just the timer's own _count) so both REST queries and the camera FOV
            // query consumer (db-service/memory-service) can feed one combined "how many queries
            // per second" number, broken out by the "operation" tag when needed.
            meterRegistry.counter("store.query.operations", "operation", metricName).increment();
        }
    }
}
