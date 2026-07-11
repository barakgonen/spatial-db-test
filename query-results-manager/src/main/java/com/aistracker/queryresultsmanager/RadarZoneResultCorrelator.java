package com.aistracker.queryresultsmanager;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.RadarZoneAnalysis;
import com.aistracker.common.sector.RadarZoneResultMessage;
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
 * Unlike {@link QueryResultCorrelator}/{@link CameraFovResultCorrelator} (a single global
 * latest-db/latest-memory slot), multiple radar zones can be active at once, so correlation is
 * keyed by zone name: each zone gets its own latest-per-architecture slot and its own analysis,
 * computed and published independently as soon as either side reports in for that zone.
 */
@Component
public class RadarZoneResultCorrelator {

    private static final Logger log = LoggerFactory.getLogger(RadarZoneResultCorrelator.class);

    private final KafkaTemplate<String, RadarZoneAnalysis> kafkaTemplate;
    private final MeterRegistry meterRegistry;

    private final Map<String, RadarZoneResultMessage> lastDbByZone = new ConcurrentHashMap<>();
    private final Map<String, RadarZoneResultMessage> lastMemoryByZone = new ConcurrentHashMap<>();
    private final Map<String, RadarZoneAnalysis> lastAnalysisByZone = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> startTimeDeltaGauges = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> targetMismatchGauges = new ConcurrentHashMap<>();

    public RadarZoneResultCorrelator(KafkaTemplate<String, RadarZoneAnalysis> kafkaTemplate, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
    }

    @KafkaListener(topics = Topics.RADAR_ZONE_RESULTS_DB, groupId = "query-results-manager",
            containerFactory = "radarZoneKafkaListenerContainerFactory")
    public void onDbResult(RadarZoneResultMessage message) {
        String zoneName = message.getZone().getName();
        lastDbByZone.put(zoneName, message);
        analyzeAndPublish(zoneName);
    }

    @KafkaListener(topics = Topics.RADAR_ZONE_RESULTS_MEMORY, groupId = "query-results-manager",
            containerFactory = "radarZoneKafkaListenerContainerFactory")
    public void onMemoryResult(RadarZoneResultMessage message) {
        String zoneName = message.getZone().getName();
        lastMemoryByZone.put(zoneName, message);
        analyzeAndPublish(zoneName);
    }

    private synchronized void analyzeAndPublish(String zoneName) {
        RadarZoneResultMessage db = lastDbByZone.get(zoneName);
        RadarZoneResultMessage memory = lastMemoryByZone.get(zoneName);

        RadarZoneAnalysis analysis = new RadarZoneAnalysis();
        analysis.setZoneName(zoneName);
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
            startTimeDeltaGauge(zoneName).set(startDelta);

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
            targetMismatchGauge(zoneName).set(onlyDb.size() + onlyMem.size());
        }

        lastAnalysisByZone.put(zoneName, analysis);
        try {
            kafkaTemplate.send(Topics.RADAR_ZONE_ANALYSIS, zoneName, analysis);
        } catch (Exception e) {
            log.warn("Failed to publish radar zone analysis for '{}': {}", zoneName, e.getMessage());
        }
    }

    private AtomicLong startTimeDeltaGauge(String zoneName) {
        return startTimeDeltaGauges.computeIfAbsent(zoneName, name -> {
            AtomicLong holder = new AtomicLong();
            meterRegistry.gauge("radar_zone_subscription_start_time_delta_ms", List.of(Tag.of("zone", name)), holder);
            return holder;
        });
    }

    private AtomicLong targetMismatchGauge(String zoneName) {
        return targetMismatchGauges.computeIfAbsent(zoneName, name -> {
            AtomicLong holder = new AtomicLong();
            meterRegistry.gauge("radar_zone_subscription_target_mismatch_count", List.of(Tag.of("zone", name)), holder);
            return holder;
        });
    }

    public Map<String, RadarZoneAnalysis> lastAnalysisByZone() {
        return Map.copyOf(lastAnalysisByZone);
    }
}
