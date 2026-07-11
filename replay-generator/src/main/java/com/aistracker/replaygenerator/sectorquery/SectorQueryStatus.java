package com.aistracker.replaygenerator.sectorquery;

public record SectorQueryStatus(String name, boolean running, long elapsedSec, long pollCount,
                                 ArchQuerySnapshot db, ArchQuerySnapshot memory, SectorQueryConfig config) {
}
