package com.aistracker.common.sector;

import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Unlike {@link SectorSubscriptionManager}/{@link CameraFovSubscriptionManager} (one active
 * config at a time), this holds a map of independently-scheduled named zones - multiple radars
 * can be active simultaneously. Upserting a zone with an existing name replaces its schedule.
 */
public class RadarZoneSubscriptionManager {

    private static final Logger log = LoggerFactory.getLogger(RadarZoneSubscriptionManager.class);

    private final String architecture;
    private final TrackQueryService queryService;
    private final Consumer<RadarZoneResultMessage> publisher;
    private final MeterRegistry meterRegistry;

    private final Map<String, ZoneState> zones = new ConcurrentHashMap<>();

    public RadarZoneSubscriptionManager(String architecture, TrackQueryService queryService,
                                         Consumer<RadarZoneResultMessage> publisher, MeterRegistry meterRegistry) {
        this.architecture = architecture;
        this.queryService = queryService;
        this.publisher = publisher;
        this.meterRegistry = meterRegistry;
    }

    public synchronized RadarZoneConfig upsertZone(RadarZoneConfig config) {
        ZoneState previous = zones.remove(config.getName());
        if (previous != null) {
            previous.executor.shutdownNow();
        }
        ZoneState state = new ZoneState(config);
        state.executor = Executors.newSingleThreadScheduledExecutor();
        zones.put(config.getName(), state);
        state.executor.scheduleAtFixedRate(() -> tick(config.getName()), 0, config.getIntervalMillis(), TimeUnit.MILLISECONDS);
        log.info("[{}] radar zone '{}' started: center=({},{}) range=[{},{}]km every {}ms", architecture,
                config.getName(), config.getCenterLat(), config.getCenterLon(),
                config.getMinRangeKm(), config.getMaxRangeKm(), config.getIntervalMillis());
        return config;
    }

    public synchronized void removeZone(String name) {
        ZoneState state = zones.remove(name);
        if (state != null) {
            state.executor.shutdownNow();
            log.info("[{}] radar zone '{}' stopped", architecture, name);
        }
    }

    public List<RadarZoneConfig> listZones() {
        return zones.values().stream().map(z -> z.config).toList();
    }

    private void tick(String zoneName) {
        ZoneState state = zones.get(zoneName);
        if (state == null) {
            return;
        }
        RadarZoneConfig config = state.config;
        Timer.Sample sample = Timer.start();
        Instant queryStartTime = Instant.now();
        List<Track> tracks = queryService.inRadarZone(config.getCenterLat(), config.getCenterLon(),
                config.getMinRangeKm(), config.getMaxRangeKm());
        Instant queryEndTime = Instant.now();
        sample.stop(meterRegistry.timer("radar_zone_subscription_query_seconds", "zone", zoneName));

        RadarZoneResultMessage message = new RadarZoneResultMessage();
        message.setArchitecture(architecture);
        message.setZone(config);
        message.setQueryStartTime(queryStartTime);
        message.setQueryEndTime(queryEndTime);
        message.setTargetIds(tracks.stream().map(Track::getShipId).toList());
        message.setTargetCount(tracks.size());

        try {
            publisher.accept(message);
        } catch (Exception e) {
            log.warn("[{}] failed to publish radar zone result for '{}': {}", architecture, zoneName, e.getMessage());
        }
    }

    private static final class ZoneState {
        final RadarZoneConfig config;
        ScheduledExecutorService executor;

        ZoneState(RadarZoneConfig config) {
            this.config = config;
        }
    }
}
