package com.aistracker.common.sector;

import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs the recurring sector query on one architecture's own storage
 * (db-service's PostGIS or memory-service's grid index, via whatever
 * {@link TrackQueryService} that service was built with) and hands each
 * result to a publish callback - decoupled from Kafka itself so this class
 * stays in {@code common} and is identical on both sides.
 */
public class SectorSubscriptionManager {

    private static final Logger log = LoggerFactory.getLogger(SectorSubscriptionManager.class);

    private final String architecture;
    private final TrackQueryService queryService;
    private final Consumer<QueryResultMessage> publisher;
    private final Timer queryTimer;

    private volatile SectorConfig config;
    private ScheduledExecutorService executor;

    public SectorSubscriptionManager(String architecture, TrackQueryService queryService,
                                      Consumer<QueryResultMessage> publisher, MeterRegistry meterRegistry) {
        this.architecture = architecture;
        this.queryService = queryService;
        this.publisher = publisher;
        this.queryTimer = meterRegistry.timer("sector_subscription_query_seconds");
    }

    public synchronized SectorConfig start(SectorConfig newConfig) {
        stopInternal();
        config = newConfig;
        executor = Executors.newSingleThreadScheduledExecutor();
        executor.scheduleAtFixedRate(this::tick, 0, newConfig.getIntervalMillis(), TimeUnit.MILLISECONDS);
        log.info("[{}] sector subscription '{}' started: [{},{} .. {},{}] every {}ms", architecture,
                newConfig.getName(), newConfig.getMinLat(), newConfig.getMinLon(),
                newConfig.getMaxLat(), newConfig.getMaxLon(), newConfig.getIntervalMillis());
        return newConfig;
    }

    public synchronized void stop() {
        stopInternal();
        log.info("[{}] sector subscription stopped", architecture);
    }

    private void stopInternal() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        config = null;
    }

    public SectorConfig currentConfig() {
        return config;
    }

    private void tick() {
        SectorConfig activeConfig = config;
        if (activeConfig == null) {
            return;
        }
        Timer.Sample sample = Timer.start();
        Instant queryStartTime = Instant.now();
        List<Track> tracks = queryService.inArea(activeConfig.getMinLat(), activeConfig.getMinLon(),
                activeConfig.getMaxLat(), activeConfig.getMaxLon());
        Instant queryEndTime = Instant.now();
        sample.stop(queryTimer);

        QueryResultMessage message = new QueryResultMessage();
        message.setArchitecture(architecture);
        message.setSector(activeConfig);
        message.setQueryStartTime(queryStartTime);
        message.setQueryEndTime(queryEndTime);
        message.setTargetIds(tracks.stream().map(Track::getShipId).toList());
        message.setTargetCount(tracks.size());

        try {
            publisher.accept(message);
        } catch (Exception e) {
            log.warn("[{}] failed to publish sector query result: {}", architecture, e.getMessage());
        }
    }
}
