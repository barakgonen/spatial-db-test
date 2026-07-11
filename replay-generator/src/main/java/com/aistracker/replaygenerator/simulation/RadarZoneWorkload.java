package com.aistracker.replaygenerator.simulation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * One radar zone's vessel workload for a benchmark run: how many simulated
 * vessels roam inside that zone and how often each reports a position
 * update. Configured per-zone (via the Benchmark Control panel, referencing
 * a zone already defined in the Radar Zones panel) so different radars can
 * be exercised at different reporting rates within the same run.
 */
public class RadarZoneWorkload {

    @NotBlank
    private String zoneName;

    @Positive
    private int vesselCount;

    @Positive
    private double updateRatePerSecPerVessel;

    public String getZoneName() {
        return zoneName;
    }

    public void setZoneName(String zoneName) {
        this.zoneName = zoneName;
    }

    public int getVesselCount() {
        return vesselCount;
    }

    public void setVesselCount(int vesselCount) {
        this.vesselCount = vesselCount;
    }

    public double getUpdateRatePerSecPerVessel() {
        return updateRatePerSecPerVessel;
    }

    public void setUpdateRatePerSecPerVessel(double updateRatePerSecPerVessel) {
        this.updateRatePerSecPerVessel = updateRatePerSecPerVessel;
    }
}
