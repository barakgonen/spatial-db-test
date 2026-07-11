package com.aistracker.replaygenerator.simulation;

import java.util.List;

public record BenchmarkStatus(String name, boolean running, long elapsedSec, long observationsSent,
                               boolean inBurst, double progressPercent, BenchmarkConfig config, List<ZoneStatus> zones) {

    /** Per-zone breakdown of a running benchmark, since each zone now has its own vessel count and rate. */
    public record ZoneStatus(String zoneName, int vesselCount, double updateRatePerSecPerVessel, long observationsSent) {
    }
}
