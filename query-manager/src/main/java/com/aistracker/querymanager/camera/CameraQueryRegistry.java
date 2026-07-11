package com.aistracker.querymanager.camera;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.CameraFovConfig;
import com.aistracker.common.sector.CameraQueryEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * The single clock driving every camera's recurring query - replaces the old design where
 * db-service and memory-service each ran their own independent, drifting per-camera timer.
 * Holds the one authoritative definition of each camera; on every tick, resolves the camera's
 * current effective course (rotating it if dynamic) and publishes one {@link CameraQueryEvent}
 * that both backends react to, tagged with a per-camera monotonic {@code eventId} so
 * query-results-manager can correlate their replies for the *exact same* query round.
 */
@Component
public class CameraQueryRegistry {

    private static final Logger log = LoggerFactory.getLogger(CameraQueryRegistry.class);
    private static final double DYNAMIC_ROTATION_DEG_PER_SEC = 1.0;

    private final KafkaTemplate<String, CameraQueryEvent> kafkaTemplate;
    private final Map<String, CameraState> cameras = new ConcurrentHashMap<>();

    public CameraQueryRegistry(KafkaTemplate<String, CameraQueryEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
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
        log.info("camera '{}' started: camera=({},{}) course={}{} halfAngle={} range={}km every {}ms",
                config.getName(), config.getCameraLat(), config.getCameraLon(), config.getCourseDeg(),
                config.isDynamic() ? " (dynamic, +" + DYNAMIC_ROTATION_DEG_PER_SEC + "deg/sec)" : "",
                config.getHalfAngleDeg(), config.getMaxRangeKm(), config.getIntervalMillis());
        return config;
    }

    public synchronized void removeCamera(String name) {
        CameraState state = cameras.remove(name);
        if (state != null) {
            state.executor.shutdownNow();
            log.info("camera '{}' stopped", name);
        }
    }

    public java.util.List<CameraFovConfig> listCameras() {
        return cameras.values().stream().map(s -> s.config).collect(Collectors.toList());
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

        CameraQueryEvent event = new CameraQueryEvent();
        event.setEventId(state.eventCounter.incrementAndGet());
        event.setCameraName(cameraName);
        event.setCameraLat(config.getCameraLat());
        event.setCameraLon(config.getCameraLon());
        event.setEffectiveCourseDeg(effectiveCourseDeg);
        event.setHalfAngleDeg(config.getHalfAngleDeg());
        event.setMaxRangeKm(config.getMaxRangeKm());
        event.setPublishedAt(Instant.now());

        try {
            kafkaTemplate.send(Topics.CAMERA_QUERY_EVENTS, cameraName, event);
        } catch (Exception e) {
            log.warn("failed to publish query event #{} for camera '{}': {}", event.getEventId(), cameraName, e.getMessage());
        }
    }

    private static final class CameraState {
        final CameraFovConfig config;
        final Instant startedAt = Instant.now();
        final AtomicLong eventCounter = new AtomicLong();
        ScheduledExecutorService executor;

        CameraState(CameraFovConfig config) {
            this.config = config;
        }
    }
}
