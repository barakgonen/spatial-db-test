package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/**
 * Published by db-service/memory-service to their own {@code camera-fov-results-*} topic in
 * reaction to consuming a {@link CameraQueryEvent} from query-manager. {@code eventId} carries
 * the event's id through so query-results-manager can correlate the two sides' replies for the
 * *exact same* query round, instead of approximating with "whatever's latest from each side."
 * Flat (no nested config) because the consumer only ever sees what the event carried - it has no
 * independent knowledge of the camera's full definition (name, interval, dynamic flag, etc.),
 * which now lives solely in query-manager.
 */
public class CameraFovResultMessage {

    private String architecture;
    private long eventId;
    private String cameraName;
    private double cameraLat;
    private double cameraLon;
    private double effectiveCourseDeg;
    private double halfAngleDeg;
    private double maxRangeKm;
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

    public long getEventId() {
        return eventId;
    }

    public void setEventId(long eventId) {
        this.eventId = eventId;
    }

    public String getCameraName() {
        return cameraName;
    }

    public void setCameraName(String cameraName) {
        this.cameraName = cameraName;
    }

    public double getCameraLat() {
        return cameraLat;
    }

    public void setCameraLat(double cameraLat) {
        this.cameraLat = cameraLat;
    }

    public double getCameraLon() {
        return cameraLon;
    }

    public void setCameraLon(double cameraLon) {
        this.cameraLon = cameraLon;
    }

    public double getEffectiveCourseDeg() {
        return effectiveCourseDeg;
    }

    public void setEffectiveCourseDeg(double effectiveCourseDeg) {
        this.effectiveCourseDeg = effectiveCourseDeg;
    }

    public double getHalfAngleDeg() {
        return halfAngleDeg;
    }

    public void setHalfAngleDeg(double halfAngleDeg) {
        this.halfAngleDeg = halfAngleDeg;
    }

    public double getMaxRangeKm() {
        return maxRangeKm;
    }

    public void setMaxRangeKm(double maxRangeKm) {
        this.maxRangeKm = maxRangeKm;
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
