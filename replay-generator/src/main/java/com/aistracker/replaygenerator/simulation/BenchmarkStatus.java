package com.aistracker.replaygenerator.simulation;

public record BenchmarkStatus(String name, boolean running, long elapsedSec, long observationsSent,
                               boolean inBurst, BenchmarkConfig config) {
}
