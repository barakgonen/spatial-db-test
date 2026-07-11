package com.aistracker.replaygenerator.simulation;

import com.aistracker.common.model.TrackObservation;
import com.aistracker.common.sector.RadarZoneConfig;
import com.aistracker.replaygenerator.client.InterfaceServiceClient;
import com.aistracker.replaygenerator.radar.RadarZoneRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Drives a single named benchmark run at a time; state lives entirely in
 * this process (not persisted to either backend), so the generator stays
 * architecture-neutral - it must not favor db-service by depending on
 * Postgres for its own bookkeeping.
 *
 * <p>Each radar zone in the run gets its own vessel group, ticking on its
 * own schedule at its own {@code updateRatePerSecPerVessel} - one zone can
 * report faster than another within the same run.
 */
@Component
public class BenchmarkRunner {

    private static final Logger log = LoggerFactory.getLogger(BenchmarkRunner.class);

    private final InterfaceServiceClient client;
    private final RadarZoneRegistry radarZoneRegistry;
    private final AtomicLong totalObservationsSent = new AtomicLong();

    private volatile RunState current;
    private ScheduledExecutorService executor;

    public BenchmarkRunner(InterfaceServiceClient client, RadarZoneRegistry radarZoneRegistry, MeterRegistry meterRegistry) {
        this.client = client;
        this.radarZoneRegistry = radarZoneRegistry;
        meterRegistry.gauge("replay.observations.sent.total", totalObservationsSent);
    }

    public synchronized BenchmarkStatus start(BenchmarkConfig config) {
        if (current != null) {
            throw new IllegalStateException("A benchmark is already running: " + current.config.getName());
        }
        List<ZoneGroup> zoneGroups = buildZoneGroups(config.getRadarZoneWorkloads());
        current = new RunState(config, zoneGroups);

        executor = Executors.newScheduledThreadPool(zoneGroups.size() + 1);
        for (ZoneGroup group : zoneGroups) {
            long periodMs = Math.max(1, Math.round(1000.0 / group.workload.getUpdateRatePerSecPerVessel()));
            executor.scheduleAtFixedRate(() -> tick(group), 0, periodMs, TimeUnit.MILLISECONDS);
        }
        executor.schedule(this::stop, config.getTotalDurationSec(), TimeUnit.SECONDS);

        log.info("Started benchmark '{}': {} radar zone(s) [{}], {}s bursts every {}s, for {}s total",
                config.getName(), zoneGroups.size(),
                zoneGroups.stream()
                        .map(g -> g.workload.getZoneName() + "=" + g.workload.getVesselCount()
                                + "v@" + g.workload.getUpdateRatePerSecPerVessel() + "/s")
                        .collect(Collectors.joining(", ")),
                config.getBurstDurationSec(), config.getBurstIntervalSec(), config.getTotalDurationSec());
        return status();
    }

    /** Resolves each workload's named radar zone (for its position/range) and spawns its confined vessel group. */
    private List<ZoneGroup> buildZoneGroups(List<RadarZoneWorkload> workloads) {
        Map<String, RadarZoneConfig> zonesByName = radarZoneRegistry.list().stream()
                .collect(Collectors.toMap(RadarZoneConfig::getName, Function.identity()));
        List<ZoneGroup> groups = new ArrayList<>();
        for (RadarZoneWorkload workload : workloads) {
            RadarZoneConfig zone = zonesByName.get(workload.getZoneName());
            if (zone == null) {
                throw new IllegalArgumentException("Unknown radar zone: " + workload.getZoneName()
                        + " - define it in the Radar Zones panel first.");
            }
            List<VesselSimulator> vessels = IntStream.range(0, workload.getVesselCount())
                    .mapToObj(i -> new VesselSimulator("SIM-" + zone.getName() + "-" + i,
                            zone.getCenterLat(), zone.getCenterLon(), zone.getMaxRangeKm()))
                    .toList();
            groups.add(new ZoneGroup(workload, vessels));
        }
        return groups;
    }

    private void tick(ZoneGroup group) {
        RunState state = current;
        if (state == null) {
            return;
        }
        long elapsedSec = Duration.between(state.startedAt, Instant.now()).getSeconds();
        boolean inBurst = (elapsedSec % state.config.getBurstIntervalSec()) < state.config.getBurstDurationSec();
        state.inBurst = inBurst;
        if (!inBurst) {
            return;
        }
        List<TrackObservation> batch = group.vessels.stream().map(VesselSimulator::tick).toList();
        client.sendBatch(batch);
        group.observationsSent.addAndGet(batch.size());
        state.observationsSent.addAndGet(batch.size());
        totalObservationsSent.addAndGet(batch.size());
    }

    public synchronized BenchmarkStatus stop() {
        BenchmarkStatus finalStatus = status();
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if (current != null) {
            log.info("Stopped benchmark '{}' after {}s, {} observations sent",
                    current.config.getName(), finalStatus.elapsedSec(), finalStatus.observationsSent());
        }
        current = null;
        return finalStatus;
    }

    public BenchmarkStatus status() {
        RunState state = current;
        if (state == null) {
            return new BenchmarkStatus(null, false, 0, 0, false, 0.0, null, List.of());
        }
        long elapsedSec = Duration.between(state.startedAt, Instant.now()).getSeconds();
        double progressPercent = Math.min(100.0, (elapsedSec * 100.0) / state.config.getTotalDurationSec());
        List<BenchmarkStatus.ZoneStatus> zoneStatuses = state.zoneGroups.stream()
                .map(g -> new BenchmarkStatus.ZoneStatus(g.workload.getZoneName(), g.workload.getVesselCount(),
                        g.workload.getUpdateRatePerSecPerVessel(), g.observationsSent.get()))
                .toList();
        return new BenchmarkStatus(state.config.getName(), true, elapsedSec,
                state.observationsSent.get(), state.inBurst, progressPercent, state.config, zoneStatuses);
    }

    private static final class RunState {
        final BenchmarkConfig config;
        final List<ZoneGroup> zoneGroups;
        final Instant startedAt = Instant.now();
        final AtomicLong observationsSent = new AtomicLong();
        volatile boolean inBurst = false;

        RunState(BenchmarkConfig config, List<ZoneGroup> zoneGroups) {
            this.config = config;
            this.zoneGroups = zoneGroups;
        }
    }

    private static final class ZoneGroup {
        final RadarZoneWorkload workload;
        final List<VesselSimulator> vessels;
        final AtomicLong observationsSent = new AtomicLong();

        ZoneGroup(RadarZoneWorkload workload, List<VesselSimulator> vessels) {
            this.workload = workload;
            this.vessels = vessels;
        }
    }
}
