package com.aistracker.replaygenerator.sectorquery;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.DoubleAdder;

/**
 * Repeatedly queries the same sector (bounding box) on both backends at a
 * configurable interval and records client-observed latency (network +
 * server processing) for each - db-service's PostGIS ST_Within query vs
 * memory-service's hand-rolled grid index - so the two geospatial query
 * approaches can be compared head to head under identical conditions.
 */
@Component
public class SectorQueryRunner {

    private static final Logger log = LoggerFactory.getLogger(SectorQueryRunner.class);

    private final TrackQueryClient dbClient;
    private final TrackQueryClient memoryClient;
    private final MeterRegistry meterRegistry;

    // Stable holders Micrometer reads from on each scrape; must not be replaced per-run.
    private final AtomicInteger dbResultCountGauge = new AtomicInteger();
    private final AtomicInteger memoryResultCountGauge = new AtomicInteger();

    private volatile RunState current;
    private ScheduledExecutorService executor;

    public SectorQueryRunner(@Qualifier("dbTrackQueryClient") TrackQueryClient dbTrackQueryClient,
                              @Qualifier("memoryTrackQueryClient") TrackQueryClient memoryTrackQueryClient,
                              MeterRegistry meterRegistry) {
        this.dbClient = dbTrackQueryClient;
        this.memoryClient = memoryTrackQueryClient;
        this.meterRegistry = meterRegistry;
        meterRegistry.gauge("sector_query_result_count", List.of(Tag.of("architecture", "db")), dbResultCountGauge);
        meterRegistry.gauge("sector_query_result_count", List.of(Tag.of("architecture", "memory")), memoryResultCountGauge);
    }

    public synchronized SectorQueryStatus start(SectorQueryConfig config) {
        if (current != null) {
            throw new IllegalStateException("A sector query benchmark is already running: " + current.config.getName());
        }
        current = new RunState(config);
        executor = Executors.newSingleThreadScheduledExecutor();
        executor.scheduleAtFixedRate(this::poll, 0, config.getIntervalMillis(), TimeUnit.MILLISECONDS);

        log.info("Started sector query benchmark '{}': sector=[{},{} .. {},{}], every {}ms",
                config.getName(), config.getMinLat(), config.getMinLon(), config.getMaxLat(), config.getMaxLon(),
                config.getIntervalMillis());
        return status();
    }

    private void poll() {
        RunState state = current;
        if (state == null) {
            return;
        }
        state.pollCount.incrementAndGet();
        pollOne(state, "db", dbClient, state.dbStats, dbResultCountGauge);
        pollOne(state, "memory", memoryClient, state.memoryStats, memoryResultCountGauge);
    }

    private void pollOne(RunState state, String architecture, TrackQueryClient client, ArchStats stats, AtomicInteger resultCountGauge) {
        long startNanos = System.nanoTime();
        try {
            int count = client.queryInArea(state.config.getMinLat(), state.config.getMinLon(),
                    state.config.getMaxLat(), state.config.getMaxLon());
            long elapsedNanos = System.nanoTime() - startNanos;
            double latencyMs = elapsedNanos / 1_000_000.0;
            stats.record(latencyMs, count);
            resultCountGauge.set(count);
            meterRegistry.timer("sector_query_latency", "architecture", architecture)
                    .record(Duration.ofNanos(elapsedNanos));
        } catch (Exception e) {
            stats.errors.incrementAndGet();
            log.warn("Sector query against {} failed: {}", architecture, e.getMessage());
        }
    }

    public synchronized SectorQueryStatus stop() {
        SectorQueryStatus finalStatus = status();
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if (current != null) {
            log.info("Stopped sector query benchmark '{}' after {} polls", current.config.getName(), finalStatus.pollCount());
        }
        current = null;
        return finalStatus;
    }

    public SectorQueryStatus status() {
        RunState state = current;
        if (state == null) {
            return new SectorQueryStatus(null, false, 0, 0, ArchQuerySnapshot.EMPTY, ArchQuerySnapshot.EMPTY, null);
        }
        long elapsedSec = Duration.between(state.startedAt, Instant.now()).getSeconds();
        return new SectorQueryStatus(state.config.getName(), true, elapsedSec, state.pollCount.get(),
                state.dbStats.snapshot(), state.memoryStats.snapshot(), state.config);
    }

    private static final class RunState {
        final SectorQueryConfig config;
        final Instant startedAt = Instant.now();
        final AtomicLong pollCount = new AtomicLong();
        final ArchStats dbStats = new ArchStats();
        final ArchStats memoryStats = new ArchStats();

        RunState(SectorQueryConfig config) {
            this.config = config;
        }
    }

    private static final class ArchStats {
        final AtomicLong samples = new AtomicLong();
        final AtomicLong errors = new AtomicLong();
        final DoubleAdder totalLatencyMs = new DoubleAdder();
        volatile double lastLatencyMs = 0;
        volatile double maxLatencyMs = 0;
        volatile int lastResultCount = 0;

        void record(double latencyMs, int resultCount) {
            samples.incrementAndGet();
            totalLatencyMs.add(latencyMs);
            lastLatencyMs = latencyMs;
            lastResultCount = resultCount;
            if (latencyMs > maxLatencyMs) {
                maxLatencyMs = latencyMs;
            }
        }

        ArchQuerySnapshot snapshot() {
            long n = samples.get();
            double avg = n == 0 ? 0 : totalLatencyMs.sum() / n;
            return new ArchQuerySnapshot(n, errors.get(), avg, maxLatencyMs, lastLatencyMs, lastResultCount);
        }
    }
}
