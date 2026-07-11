package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/**
 * Published by query-results-manager to {@code sector-query-analysis} every time it has a fresh
 * pair (or a lone update while waiting on the other side) - the comparison the UI/Grafana read.
 */
public class SectorQueryAnalysis {

    private Instant analyzedAt;
    private QueryResultMessage db;
    private QueryResultMessage memory;
    private Long dbQueryTimeMs;
    private Long memoryQueryTimeMs;
    private Long startTimeDeltaMs;
    private int commonCount;
    private List<String> onlyInDb;
    private List<String> onlyInMemory;
    private boolean matched;

    public QueryResultMessage getDb() {
        return db;
    }

    public void setDb(QueryResultMessage db) {
        this.db = db;
    }

    public QueryResultMessage getMemory() {
        return memory;
    }

    public void setMemory(QueryResultMessage memory) {
        this.memory = memory;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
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
