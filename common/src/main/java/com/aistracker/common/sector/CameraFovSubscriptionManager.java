package com.aistracker.common.sector;

import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs the recurring camera field-of-view query on one architecture's own
 * storage (via {@link TrackQueryService#inFieldOfView}). Unlike
 * {@link SectorSubscriptionManager} (one active config at a time), this
 * holds a map of independently-scheduled named cameras - multiple cameras
 * can be active simultaneously, mirroring {@link RadarZoneSubscriptionManager}.
 * Upserting a camera with an existing name replaces its schedule.
 */
public class CameraFovSubscriptionManager {

    private static final Logger log = LoggerFactory.getLogger(CameraFovSubscriptionManager.class);
    private static final double DYNAMIC_ROTATION_DEG_PER_SEC = 1.0;

    private final String architecture;
    private final TrackQueryService queryService;
    private final Consumer<CameraFovResultMessage> publisher;
    private final MeterRegistry meterRegistry;

    private final Map<String, CameraState> cameras = new ConcurrentHashMap<>();

    public CameraFovSubscriptionManager(String architecture, TrackQueryService queryService,
                                         Consumer<CameraFovResultMessage> publisher, MeterRegistry meterRegistry) {
        this.architecture = architecture;
        this.queryService = queryService;
        this.publisher = publisher;
        this.meterRegistry = meterRegistry;
    }

    public synchronized CameraFovConfig upsertCamera(CameraFovConfig config) {
        CameraState previous = cameras.remove(config.getName());
        if (previous != null) {
            previous.executor.shutdownNow();
        }
        CameraState state = new CameraState(config);
        state.executor = Executors.newSingleThreadScheduledExecutor();
        cameras.put(config.getName(), state);
        state.executor.scheduleAtFixedRate(() -> tick(config.getName()), 0, config.getIntervalMillis(), TimeUnit.MILLISECONDS);
        log.info("[{}] camera '{}' started: camera=({},{}) course={}{} halfAngle={} range={}km every {}ms", architecture,
                config.getName(), config.getCameraLat(), config.getCameraLon(), config.getCourseDeg(),
                config.isDynamic() ? " (dynamic, +" + DYNAMIC_ROTATION_DEG_PER_SEC + "deg/sec)" : "",
                config.getHalfAngleDeg(), config.getMaxRangeKm(), config.getIntervalMillis());
        return config;
    }

    public synchronized void removeCamera(String name) {
        CameraState state = cameras.remove(name);
        if (state != null) {
            state.executor.shutdownNow();
            log.info("[{}] camera '{}' stopped", architecture, name);
        }
    }

    public List<CameraFovConfig> listCameras() {
        return cameras.values().stream().map(c -> c.config).toList();
    }

    private void tick(String cameraName) {
        CameraState state = cameras.get(cameraName);
        if (state == null) {
            return;
        }
        CameraFovConfig config = state.config;
        double effectiveCourseDeg = config.getCourseDeg();
        if (config.isDynamic()) {
            long elapsedSec = Duration.between(state.startedAt, Instant.now()).getSeconds();
            effectiveCourseDeg = (config.getCourseDeg() + elapsedSec * DYNAMIC_ROTATION_DEG_PER_SEC) % 360.0;
        }

        Timer.Sample sample = Timer.start();
        Instant queryStartTime = Instant.now();
        List<Track> tracks = queryService.inFieldOfView(config.getCameraLat(), config.getCameraLon(),
                effectiveCourseDeg, config.getHalfAngleDeg(), config.getMaxRangeKm());
        Instant queryEndTime = Instant.now();
        sample.stop(meterRegistry.timer("camera_fov_subscription_query_seconds", "camera", cameraName));

        CameraFovResultMessage message = new CameraFovResultMessage();
        message.setArchitecture(architecture);
        message.setCamera(config);
        message.setEffectiveCourseDeg(effectiveCourseDeg);
        message.setQueryStartTime(queryStartTime);
        message.setQueryEndTime(queryEndTime);
        message.setTargetIds(tracks.stream().map(Track::getShipId).toList());
        message.setTargetCount(tracks.size());

        try {
            publisher.accept(message);
        } catch (Exception e) {
            log.warn("[{}] failed to publish camera FOV result for '{}': {}", architecture, cameraName, e.getMessage());
        }
    }

    private static final class CameraState {
        final CameraFovConfig config;
        final Instant startedAt = Instant.now();
        ScheduledExecutorService executor;

        CameraState(CameraFovConfig config) {
            this.config = config;
        }
    }
}
