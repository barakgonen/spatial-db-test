package com.aistracker.replaygenerator.simulation;

import com.aistracker.common.model.TrackObservation;
import com.aistracker.replaygenerator.client.InterfaceServiceClient;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

/**
 * Drives a single named benchmark run at a time; state lives entirely in
 * this process (not persisted to either backend), so the generator stays
 * architecture-neutral - it must not favor db-service by depending on
 * Postgres for its own bookkeeping.
 */
@Component
public class BenchmarkRunner {

    private static final Logger log = LoggerFactory.getLogger(BenchmarkRunner.class);

    private final InterfaceServiceClient client;
    private final AtomicLong totalObservationsSent = new AtomicLong();

    private volatile RunState current;
    private ScheduledExecutorService executor;

    public BenchmarkRunner(InterfaceServiceClient client, MeterRegistry meterRegistry) {
        this.client = client;
        meterRegistry.gauge("replay.observations.sent.total", totalObservationsSent);
    }

    public synchronized BenchmarkStatus start(BenchmarkConfig config) {
        if (current != null) {
            throw new IllegalStateException("A benchmark is already running: " + current.config.getName());
        }
        List<VesselSimulator> vessels = IntStream.range(0, config.getVesselCount())
                .mapToObj(i -> new VesselSimulator("SIM-" + i))
                .toList();
        current = new RunState(config, vessels);

        executor = Executors.newSingleThreadScheduledExecutor();
        long periodMs = Math.max(1, Math.round(1000.0 / config.getUpdateRatePerSecPerVessel()));
        executor.scheduleAtFixedRate(this::tick, 0, periodMs, TimeUnit.MILLISECONDS);
        executor.schedule(this::stop, config.getTotalDurationSec(), TimeUnit.SECONDS);

        log.info("Started benchmark '{}': {} vessels, {}/sec/vessel during {}s bursts every {}s, for {}s total",
                config.getName(), config.getVesselCount(), config.getUpdateRatePerSecPerVessel(),
                config.getBurstDurationSec(), config.getBurstIntervalSec(), config.getTotalDurationSec());
        return status();
    }

    private void tick() {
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
        List<TrackObservation> batch = state.vessels.stream().map(VesselSimulator::tick).toList();
        client.sendBatch(batch);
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
            return new BenchmarkStatus(null, false, 0, 0, false, null);
        }
        long elapsedSec = Duration.between(state.startedAt, Instant.now()).getSeconds();
        return new BenchmarkStatus(state.config.getName(), true, elapsedSec,
                state.observationsSent.get(), state.inBurst, state.config);
    }

    private static final class RunState {
        final BenchmarkConfig config;
        final List<VesselSimulator> vessels;
        final Instant startedAt = Instant.now();
        final AtomicLong observationsSent = new AtomicLong();
        volatile boolean inBurst = false;

        RunState(BenchmarkConfig config, List<VesselSimulator> vessels) {
            this.config = config;
            this.vessels = vessels;
        }
    }
}
