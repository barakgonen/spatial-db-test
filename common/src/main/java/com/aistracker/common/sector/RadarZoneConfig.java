package com.aistracker.common.sector;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * A named radar's coverage circle: (centerLat, centerLon) out to
 * {@code maxRangeKm}. Purely a traffic-generation confinement -
 * replay-generator spawns/roams vessels inside this circle for whichever
 * benchmark workload references it by name. Radar zones do not query
 * either backend; that comparison is Camera FOV's job. Multiple radar
 * zones can be active at once, identified by {@code name} - upserting a
 * zone with an existing name replaces its config in place.
 */
public class RadarZoneConfig {

    @NotBlank
    private String name;

    @NotNull
    private Double centerLat;
    @NotNull
    private Double centerLon;

    @NotNull
    private Double maxRangeKm;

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

    public Double getMaxRangeKm() {
        return maxRangeKm;
    }

    public void setMaxRangeKm(Double maxRangeKm) {
        this.maxRangeKm = maxRangeKm;
    }
}
