package com.aistracker.replaygenerator.simulation;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * Configurable benchmark workload, per the spec's example:
 * "300 vessels, 20 updates/sec, 40s burst every 1 minute, 30 minute duration".
 * {@code updateRatePerSecPerVessel} applies only during burst windows; the
 * generator is silent between bursts, so effective peak throughput is
 * {@code vesselCount * updateRatePerSecPerVessel} messages/sec.
 */
public class BenchmarkConfig {

    @NotBlank
    private String name;

    @Positive
    private int vesselCount = 100;

    @Positive
    private double updateRatePerSecPerVessel = 1.0;

    @Positive
    private int burstDurationSec = 40;

    @Positive
    private int burstIntervalSec = 60;

    @Min(1)
    private int totalDurationSec = 1800;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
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

    public int getBurstDurationSec() {
        return burstDurationSec;
    }

    public void setBurstDurationSec(int burstDurationSec) {
        this.burstDurationSec = burstDurationSec;
    }

    public int getBurstIntervalSec() {
        return burstIntervalSec;
    }

    public void setBurstIntervalSec(int burstIntervalSec) {
        this.burstIntervalSec = burstIntervalSec;
    }

    public int getTotalDurationSec() {
        return totalDurationSec;
    }

    public void setTotalDurationSec(int totalDurationSec) {
        this.totalDurationSec = totalDurationSec;
    }
}
