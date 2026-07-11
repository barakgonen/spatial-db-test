package com.aistracker.queryresultsmanager;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.CameraFovAnalysis;
import com.aistracker.common.sector.CameraFovResultMessage;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Correlates the two architectures' replies to the *same* query-manager event, keyed by
 * (cameraName, eventId) - an exact pairing. Before query-manager existed, each side ran its own
 * independent, drifting schedule, so correlation could only approximate "whatever's latest from
 * each side"; now both sides react to the identical event, so a real 1:1 match is possible.
 */
@Component
public class CameraFovResultCorrelator {

    private static final Logger log = LoggerFactory.getLogger(CameraFovResultCorrelator.class);
    /** Bounds memory per camera if one side never replies for some event (lost message, restart window, ...). */
    private static final int MAX_PENDING_PER_CAMERA = 50;

    private final KafkaTemplate<String, CameraFovAnalysis> kafkaTemplate;
    private final MeterRegistry meterRegistry;

    // eventId -> [dbResult, memoryResult], per camera. Entries are removed as soon as both arrive.
    private final Map<String, NavigableMap<Long, CameraFovResultMessage[]>> pendingByCamera = new ConcurrentHashMap<>();
    private final Map<String, CameraFovAnalysis> lastAnalysisByCamera = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> startTimeDeltaGauges = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> targetMismatchGauges = new ConcurrentHashMap<>();

    public CameraFovResultCorrelator(KafkaTemplate<String, CameraFovAnalysis> kafkaTemplate, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
    }

    @KafkaListener(topics = Topics.CAMERA_FOV_RESULTS_DB, groupId = "query-results-manager",
            containerFactory = "cameraFovKafkaListenerContainerFactory")
    public void onDbResult(CameraFovResultMessage message) {
        accept(message, 0);
    }

    @KafkaListener(topics = Topics.CAMERA_FOV_RESULTS_MEMORY, groupId = "query-results-manager",
            containerFactory = "cameraFovKafkaListenerContainerFactory")
    public void onMemoryResult(CameraFovResultMessage message) {
        accept(message, 1);
    }

    private synchronized void accept(CameraFovResultMessage message, int slot) {
        String cameraName = message.getCameraName();
        NavigableMap<Long, CameraFovResultMessage[]> pending = pendingByCamera.computeIfAbsent(cameraName, n -> new TreeMap<>());
        CameraFovResultMessage[] pair = pending.computeIfAbsent(message.getEventId(), id -> new CameraFovResultMessage[2]);
        pair[slot] = message;

        if (pair[0] != null && pair[1] != null) {
            publishAnalysis(cameraName, message.getEventId(), pair[0], pair[1]);
            pending.remove(message.getEventId());
        }

        while (pending.size() > MAX_PENDING_PER_CAMERA) {
            pending.pollFirstEntry();
        }
    }

    private void publishAnalysis(String cameraName, long eventId, CameraFovResultMessage db, CameraFovResultMessage memory) {
        CameraFovAnalysis analysis = new CameraFovAnalysis();
        analysis.setCameraName(cameraName);
        analysis.setEventId(eventId);
        analysis.setAnalyzedAt(Instant.now());
        analysis.setDb(db);
        analysis.setMemory(memory);

        analysis.setDbQueryTimeMs(Duration.between(db.getQueryStartTime(), db.getQueryEndTime()).toMillis());
        analysis.setMemoryQueryTimeMs(Duration.between(memory.getQueryStartTime(), memory.getQueryEndTime()).toMillis());

        long startDelta = Math.abs(Duration.between(db.getQueryStartTime(), memory.getQueryStartTime()).toMillis());
        analysis.setStartTimeDeltaMs(startDelta);
        startTimeDeltaGauge(cameraName).set(startDelta);

        Set<String> dbIds = new HashSet<>(db.getTargetIds());
        Set<String> memIds = new HashSet<>(memory.getTargetIds());
        Set<String> onlyDb = new HashSet<>(dbIds);
        onlyDb.removeAll(memIds);
        Set<String> onlyMem = new HashSet<>(memIds);
        onlyMem.removeAll(dbIds);
        Set<String> common = new HashSet<>(dbIds);
        common.retainAll(memIds);

        analysis.setOnlyInDb(new ArrayList<>(onlyDb));
        analysis.setOnlyInMemory(new ArrayList<>(onlyMem));
        analysis.setCommonCount(common.size());
        analysis.setMatched(onlyDb.isEmpty() && onlyMem.isEmpty());
        targetMismatchGauge(cameraName).set(onlyDb.size() + onlyMem.size());

        lastAnalysisByCamera.put(cameraName, analysis);
        try {
            kafkaTemplate.send(Topics.CAMERA_FOV_ANALYSIS, cameraName, analysis);
        } catch (Exception e) {
            log.warn("Failed to publish camera FOV analysis for '{}' event #{}: {}", cameraName, eventId, e.getMessage());
        }
    }

    private AtomicLong startTimeDeltaGauge(String cameraName) {
        return startTimeDeltaGauges.computeIfAbsent(cameraName, name -> {
            AtomicLong holder = new AtomicLong();
            meterRegistry.gauge("camera_fov_subscription_start_time_delta_ms", List.of(Tag.of("camera", name)), holder);
            return holder;
        });
    }

    private AtomicLong targetMismatchGauge(String cameraName) {
        return targetMismatchGauges.computeIfAbsent(cameraName, name -> {
            AtomicLong holder = new AtomicLong();
            meterRegistry.gauge("camera_fov_subscription_target_mismatch_count", List.of(Tag.of("camera", name)), holder);
            return holder;
        });
    }

    public Map<String, CameraFovAnalysis> lastAnalysisByCamera() {
        return Map.copyOf(lastAnalysisByCamera);
    }
}
