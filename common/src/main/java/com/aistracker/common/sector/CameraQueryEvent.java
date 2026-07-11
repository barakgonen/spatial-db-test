package com.aistracker.common.sector;

import java.time.Instant;

/**
 * Published by query-manager on its own per-camera timer - the single shared trigger both
 * db-service and memory-service react to for a given camera, instead of each side running its
 * own independent, drifting schedule. {@code eventId} is a per-camera monotonic counter (1, 2,
 * 3, ...), so query-results-manager can correlate the two sides' {@link CameraFovResultMessage}
 * replies for the *exact same* query round rather than approximating with "whatever's latest."
 * {@code effectiveCourseDeg} is resolved here (including dynamic rotation) so both sides query
 * with byte-identical parameters, not just a byte-identical camera name/config.
 */
public class CameraQueryEvent {

    private long eventId;
    private String cameraName;
    private double cameraLat;
    private double cameraLon;
    private double effectiveCourseDeg;
    private double halfAngleDeg;
    private double maxRangeKm;
    private Instant publishedAt;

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

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }
}
