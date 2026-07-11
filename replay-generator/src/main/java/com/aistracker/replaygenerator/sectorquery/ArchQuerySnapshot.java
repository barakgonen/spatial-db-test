package com.aistracker.replaygenerator.sectorquery;

public record ArchQuerySnapshot(long samples, long errors, double avgLatencyMs, double maxLatencyMs,
                                 double lastLatencyMs, int lastResultCount) {

    static final ArchQuerySnapshot EMPTY = new ArchQuerySnapshot(0, 0, 0, 0, 0, 0);
}
