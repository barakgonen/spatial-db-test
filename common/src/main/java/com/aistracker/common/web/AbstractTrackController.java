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

    private <T> T timed(String metricName, Supplier<T> supplier) {
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            return supplier.get();
        } finally {
            sample.stop(meterRegistry.timer(metricName));
        }
    }
}
