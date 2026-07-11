package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/**
 * Published by db-service/memory-service to their own {@code sector-query-results-*} topic on
 * every tick of an active sector subscription. {@code query-results-manager} correlates the
 * latest message from each architecture to build a {@link SectorQueryAnalysis}.
 */
public class QueryResultMessage {

    private String architecture;
    private SectorConfig sector;
    private Instant queryStartTime;
    private Instant queryEndTime;
    private List<String> targetIds;
    private int targetCount;

    public QueryResultMessage() {
    }

    public String getArchitecture() {
        return architecture;
    }

    public void setArchitecture(String architecture) {
        this.architecture = architecture;
    }

    public SectorConfig getSector() {
        return sector;
    }

    public void setSector(SectorConfig sector) {
        this.sector = sector;
    }

    public Instant getQueryStartTime() {
        return queryStartTime;
    }

    public void setQueryStartTime(Instant queryStartTime) {
        this.queryStartTime = queryStartTime;
    }

    public Instant getQueryEndTime() {
        return queryEndTime;
    }

    public void setQueryEndTime(Instant queryEndTime) {
        this.queryEndTime = queryEndTime;
    }

    public List<String> getTargetIds() {
        return targetIds;
    }

    public void setTargetIds(List<String> targetIds) {
        this.targetIds = targetIds;
    }

    public int getTargetCount() {
        return targetCount;
    }

    public void setTargetCount(int targetCount) {
        this.targetCount = targetCount;
    }
}
