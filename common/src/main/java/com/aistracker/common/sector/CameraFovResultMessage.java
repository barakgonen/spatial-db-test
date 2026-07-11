package com.aistracker.common.sector;

import java.time.Instant;
import java.util.List;

/**
 * Published by db-service/memory-service to their own {@code camera-fov-results-*} topic on every
 * tick of an active camera FOV subscription. Structurally mirrors {@link QueryResultMessage} but
 * carries a {@link CameraFovConfig} instead of a {@link SectorConfig} - kept as a distinct type
 * rather than a generic payload so each Kafka consumer factory can deserialize to a concrete class
 * without type headers (see websocket-gateway's per-topic container factories).
 */
public class CameraFovResultMessage {

    private String architecture;
    private CameraFovConfig camera;
    /** The course actually used for this tick's query - equal to {@code camera.courseDeg} unless the camera is dynamic, in which case it's rotated for elapsed time since the camera was created. */
    private double effectiveCourseDeg;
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

    public CameraFovConfig getCamera() {
        return camera;
    }

    public void setCamera(CameraFovConfig camera) {
        this.camera = camera;
    }

    public double getEffectiveCourseDeg() {
        return effectiveCourseDeg;
    }

    public void setEffectiveCourseDeg(double effectiveCourseDeg) {
        this.effectiveCourseDeg = effectiveCourseDeg;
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
