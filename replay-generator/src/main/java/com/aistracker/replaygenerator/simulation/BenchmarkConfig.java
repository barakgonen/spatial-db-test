package com.aistracker.replaygenerator.simulation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;

import java.util.List;

/**
 * Configurable benchmark workload, per the spec's example:
 * "300 vessels, 20 updates/sec, 40s burst every 1 minute, 30 minute duration",
 * generalized so each radar zone gets its own vessel count and reporting
 * rate ({@link RadarZoneWorkload}) - a zone with more/faster-reporting
 * vessels can be benchmarked alongside a sparser one in the same run.
 * {@code updateRatePerSecPerVessel} applies only during burst windows; the
 * generator is silent between bursts, so effective peak throughput for a
 * zone is {@code vesselCount * updateRatePerSecPerVessel} messages/sec.
 */
public class BenchmarkConfig {

    @NotBlank
    private String name;

    @NotEmpty
    private List<@Valid RadarZoneWorkload> radarZoneWorkloads;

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

    public List<RadarZoneWorkload> getRadarZoneWorkloads() {
        return radarZoneWorkloads;
    }

    public void setRadarZoneWorkloads(List<RadarZoneWorkload> radarZoneWorkloads) {
        this.radarZoneWorkloads = radarZoneWorkloads;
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
