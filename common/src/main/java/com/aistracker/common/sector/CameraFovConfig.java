package com.aistracker.common.sector;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * A camera's position and field of view, sent to db-service/memory-service to start or update a
 * recurring "targets currently in view" query. Course is compass bearing (0=North, clockwise);
 * the camera sees targets within {@code halfAngleDeg} of {@code courseDeg} and {@code maxRangeKm}.
 */
public class CameraFovConfig {

    @NotBlank
    private String name;

    @NotNull
    private Double cameraLat;
    @NotNull
    private Double cameraLon;

    @NotNull
    private Double courseDeg;

    @DecimalMin("0.0")
    @DecimalMax("180.0")
    private double halfAngleDeg = 15.0;

    @Positive
    private double maxRangeKm = 200.0;

    @Min(10)
    private long intervalMillis = 1000;

    /** If true, the camera's course rotates clockwise 1 deg/sec at query time instead of staying fixed at {@code courseDeg}. */
    private boolean dynamic = false;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Double getCameraLat() {
        return cameraLat;
    }

    public void setCameraLat(Double cameraLat) {
        this.cameraLat = cameraLat;
    }

    public Double getCameraLon() {
        return cameraLon;
    }

    public void setCameraLon(Double cameraLon) {
        this.cameraLon = cameraLon;
    }

    public Double getCourseDeg() {
        return courseDeg;
    }

    public void setCourseDeg(Double courseDeg) {
        this.courseDeg = courseDeg;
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

    public long getIntervalMillis() {
        return intervalMillis;
    }

    public void setIntervalMillis(long intervalMillis) {
        this.intervalMillis = intervalMillis;
    }

    public boolean isDynamic() {
        return dynamic;
    }

    public void setDynamic(boolean dynamic) {
        this.dynamic = dynamic;
    }
}
