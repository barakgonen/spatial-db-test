package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/** Published by query-results-manager to {@code camera-fov-analysis} - the UI/Grafana comparison for the camera FOV query. */
public class CameraFovAnalysis {

    private String cameraName;
    /** The query-manager event this comparison answers - both db and memory reacted to this exact same event. */
    private long eventId;
    private Instant analyzedAt;
    private CameraFovResultMessage db;
    private CameraFovResultMessage memory;
    private Long dbQueryTimeMs;
    private Long memoryQueryTimeMs;
    private Long startTimeDeltaMs;
    private int commonCount;
    private List<String> onlyInDb;
    private List<String> onlyInMemory;
    private boolean matched;

    public String getCameraName() {
        return cameraName;
    }

    public void setCameraName(String cameraName) {
        this.cameraName = cameraName;
    }

    public long getEventId() {
        return eventId;
    }

    public void setEventId(long eventId) {
        this.eventId = eventId;
    }

    public Instant getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(Instant analyzedAt) {
        this.analyzedAt = analyzedAt;
    }

    public CameraFovResultMessage getDb() {
        return db;
    }

    public void setDb(CameraFovResultMessage db) {
        this.db = db;
    }

    public CameraFovResultMessage getMemory() {
        return memory;
    }

    public void setMemory(CameraFovResultMessage memory) {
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
