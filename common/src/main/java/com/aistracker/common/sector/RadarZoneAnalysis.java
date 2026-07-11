package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/** Published by query-results-manager to {@code radar-zone-analysis}, one message per zone name. */
public class RadarZoneAnalysis {

    private String zoneName;
    private Instant analyzedAt;
    private RadarZoneResultMessage db;
    private RadarZoneResultMessage memory;
    private Long dbQueryTimeMs;
    private Long memoryQueryTimeMs;
    private Long startTimeDeltaMs;
    private int commonCount;
    private List<String> onlyInDb;
    private List<String> onlyInMemory;
    private boolean matched;

    public String getZoneName() {
        return zoneName;
    }

    public void setZoneName(String zoneName) {
        this.zoneName = zoneName;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
    }

    public RadarZoneResultMessage getDb() {
        return db;
    }

    public void setDb(RadarZoneResultMessage db) {
        this.db = db;
    }

    public RadarZoneResultMessage getMemory() {
        return memory;
    }

    public void setMemory(RadarZoneResultMessage memory) {
        this.memory = memory;
    }

    public Long getDbQueryTimeMs() {
        return dbQueryTimeMs;
    }

    public void setDbQueryTimeMs(Long dbQueryTimeMs) {
        this.dbQueryTimeMs = dbQueryTimeMs;
    }

    public Long getMemoryQueryTimeMs() {
        return memoryQueryTimeMs;
    }

    public void setMemoryQueryTimeMs(Long memoryQueryTimeMs) {
        this.memoryQueryTimeMs = memoryQueryTimeMs;
    }

    public Long getStartTimeDeltaMs() {
        return startTimeDeltaMs;
    }

    public void setStartTimeDeltaMs(Long startTimeDeltaMs) {
        this.startTimeDeltaMs = startTimeDeltaMs;
    }

    public int getCommonCount() {
        return commonCount;
    }

    public void setCommonCount(int commonCount) {
        this.commonCount = commonCount;
    }

    public List<String> getOnlyInDb() {
        return onlyInDb;
    }

    public void setOnlyInDb(List<String> onlyInDb) {
        this.onlyInDb = onlyInDb;
    }

    public List<String> getOnlyInMemory() {
        return onlyInMemory;
    }

    public void setOnlyInMemory(List<String> onlyInMemory) {
        this.onlyInMemory = onlyInMemory;
    }

    public boolean isMatched() {
        return matched;
    }

    public void setMatched(boolean matched) {
        this.matched = matched;
    }
}
