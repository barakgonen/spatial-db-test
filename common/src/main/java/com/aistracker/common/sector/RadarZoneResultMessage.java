package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/**
 * Published by db-service/memory-service to their own {@code radar-zone-results-*} topic on every
 * tick of an active radar zone. Structurally mirrors {@link QueryResultMessage}/{@link CameraFovResultMessage}.
 */
public class RadarZoneResultMessage {

    private String architecture;
    private RadarZoneConfig zone;
    private Instant queryStartTime;
    private Instant queryEndTime;
    private List<String> targetIds;
    private int targetCount;

    public String getArchitecture() {
        return architecture;
    }

    public void setArchitecture(String architecture) {
        this.architecture = architecture;
    }

    public RadarZoneConfig getZone() {
        return zone;
    }

    public void setZone(RadarZoneConfig zone) {
        this.zone = zone;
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
