package com.aistracker.common.sector;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * A named radar's static coverage annulus: everything between
 * {@code minRangeKm} (the near-field blind zone, 0 for none) and
 * {@code maxRangeKm} of (centerLat, centerLon), in every direction. Unlike
 * the sector/camera-FOV subscriptions, multiple radar zones can be active
 * at once, identified by {@code name} - upserting a zone with an existing
 * name replaces its config in place.
 */
public class RadarZoneConfig {

    @NotBlank
    private String name;

    @NotNull
    private Double centerLat;
    @NotNull
    private Double centerLon;

    @PositiveOrZero
    private double minRangeKm = 0.0;

    @NotNull
    private Double maxRangeKm;

    @Min(10)
    private long intervalMillis = 1000;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Double getCenterLat() {
        return centerLat;
    }

    public void setCenterLat(Double centerLat) {
        this.centerLat = centerLat;
    }

    public Double getCenterLon() {
        return centerLon;
    }

    public void setCenterLon(Double centerLon) {
        this.centerLon = centerLon;
    }

    public double getMinRangeKm() {
        return minRangeKm;
    }

    public void setMinRangeKm(double minRangeKm) {
        this.minRangeKm = minRangeKm;
    }

    public Double getMaxRangeKm() {
        return maxRangeKm;
    }

    public void setMaxRangeKm(Double maxRangeKm) {
        this.maxRangeKm = maxRangeKm;
    }

    public long getIntervalMillis() {
        return intervalMillis;
    }

    public void setIntervalMillis(long intervalMillis) {
        this.intervalMillis = intervalMillis;
    }
}
