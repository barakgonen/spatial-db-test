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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Unlike {@link QueryResultCorrelator} (a single global latest-db/latest-memory slot), multiple
 * cameras can be active at once, so correlation is keyed by camera name - mirrors
 * {@link RadarZoneResultCorrelator}. Each camera gets its own latest-per-architecture slot and
 * its own analysis, computed and published independently as soon as either side reports in.
 */
@Component
public class CameraFovResultCorrelator {

    private static final Logger log = LoggerFactory.getLogger(CameraFovResultCorrelator.class);

    private final KafkaTemplate<String, CameraFovAnalysis> kafkaTemplate;
    private final MeterRegistry meterRegistry;

    private final Map<String, CameraFovResultMessage> lastDbByCamera = new ConcurrentHashMap<>();
    private final Map<String, CameraFovResultMessage> lastMemoryByCamera = new ConcurrentHashMap<>();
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
        String cameraName = message.getCamera().getName();
        lastDbByCamera.put(cameraName, message);
        analyzeAndPublish(cameraName);
    }

    @KafkaListener(topics = Topics.CAMERA_FOV_RESULTS_MEMORY, groupId = "query-results-manager",
            containerFactory = "cameraFovKafkaListenerContainerFactory")
    public void onMemoryResult(CameraFovResultMessage message) {
        String cameraName = message.getCamera().getName();
        lastMemoryByCamera.put(cameraName, message);
        analyzeAndPublish(cameraName);
    }

    private synchronized void analyzeAndPublish(String cameraName) {
        CameraFovResultMessage db = lastDbByCamera.get(cameraName);
        CameraFovResultMessage memory = lastMemoryByCamera.get(cameraName);

        CameraFovAnalysis analysis = new CameraFovAnalysis();
        analysis.setCameraName(cameraName);
        analysis.setAnalyzedAt(Instant.now());
        analysis.setDb(db);
        analysis.setMemory(memory);
        analysis.setOnlyInDb(List.of());
        analysis.setOnlyInMemory(List.of());

        if (db != null) {
            analysis.setDbQueryTimeMs(Duration.between(db.getQueryStartTime(), db.getQueryEndTime()).toMillis());
        }
        if (memory != null) {
            analysis.setMemoryQueryTimeMs(Duration.between(memory.getQueryStartTime(), memory.getQueryEndTime()).toMillis());
        }

        if (db != null && memory != null) {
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
        }

        lastAnalysisByCamera.put(cameraName, analysis);
        try {
            kafkaTemplate.send(Topics.CAMERA_FOV_ANALYSIS, cameraName, analysis);
        } catch (Exception e) {
            log.warn("Failed to publish camera FOV analysis for '{}': {}", cameraName, e.getMessage());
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
