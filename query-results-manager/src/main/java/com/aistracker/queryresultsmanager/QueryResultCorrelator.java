package com.aistracker.queryresultsmanager;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.QueryResultMessage;
import com.aistracker.common.sector.SectorQueryAnalysis;
import io.micrometer.core.instrument.MeterRegistry;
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
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Correlates the two independent per-architecture result streams for a
 * sector subscription: keeps the latest message from each side, and on
 * every new arrival re-derives a {@link SectorQueryAnalysis} - per-side
 * query time, how far apart the two schedules' start times drifted, and
 * whether the two architectures agree on which targets are in the sector.
 */
@Component
public class QueryResultCorrelator {

    private static final Logger log = LoggerFactory.getLogger(QueryResultCorrelator.class);

    private final KafkaTemplate<String, SectorQueryAnalysis> kafkaTemplate;
    private final AtomicLong startTimeDeltaGauge = new AtomicLong();
    private final AtomicLong targetMismatchGauge = new AtomicLong();

    private volatile QueryResultMessage lastDb;
    private volatile QueryResultMessage lastMemory;
    private volatile SectorQueryAnalysis lastAnalysis;

    public QueryResultCorrelator(KafkaTemplate<String, SectorQueryAnalysis> kafkaTemplate, MeterRegistry meterRegistry) {
        this.kafkaTemplate = kafkaTemplate;
        meterRegistry.gauge("sector_subscription_start_time_delta_ms", startTimeDeltaGauge);
        meterRegistry.gauge("sector_subscription_target_mismatch_count", targetMismatchGauge);
    }

    @KafkaListener(topics = Topics.SECTOR_QUERY_RESULTS_DB, groupId = "query-results-manager")
    public synchronized void onDbResult(QueryResultMessage message) {
        lastDb = message;
        analyzeAndPublish();
    }

    @KafkaListener(topics = Topics.SECTOR_QUERY_RESULTS_MEMORY, groupId = "query-results-manager")
    public synchronized void onMemoryResult(QueryResultMessage message) {
        lastMemory = message;
        analyzeAndPublish();
    }

    private void analyzeAndPublish() {
        SectorQueryAnalysis analysis = new SectorQueryAnalysis();
        analysis.setAnalyzedAt(Instant.now());
        analysis.setDb(lastDb);
        analysis.setMemory(lastMemory);
        analysis.setOnlyInDb(List.of());
        analysis.setOnlyInMemory(List.of());

        if (lastDb != null) {
            analysis.setDbQueryTimeMs(Duration.between(lastDb.getQueryStartTime(), lastDb.getQueryEndTime()).toMillis());
        }
        if (lastMemory != null) {
            analysis.setMemoryQueryTimeMs(Duration.between(lastMemory.getQueryStartTime(), lastMemory.getQueryEndTime()).toMillis());
        }

        if (lastDb != null && lastMemory != null) {
            long startDelta = Math.abs(Duration.between(lastDb.getQueryStartTime(), lastMemory.getQueryStartTime()).toMillis());
            analysis.setStartTimeDeltaMs(startDelta);
            startTimeDeltaGauge.set(startDelta);

            Set<String> dbIds = new HashSet<>(lastDb.getTargetIds());
            Set<String> memIds = new HashSet<>(lastMemory.getTargetIds());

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
            targetMismatchGauge.set(onlyDb.size() + onlyMem.size());
        }

        lastAnalysis = analysis;
        String key = lastDb != null ? lastDb.getSector().getName()
                : lastMemory != null ? lastMemory.getSector().getName() : "unknown";
        try {
            kafkaTemplate.send(Topics.SECTOR_QUERY_ANALYSIS, key, analysis);
        } catch (Exception e) {
            log.warn("Failed to publish sector query analysis: {}", e.getMessage());
        }
    }

    public SectorQueryAnalysis lastAnalysis() {
        return lastAnalysis;
    }
}
