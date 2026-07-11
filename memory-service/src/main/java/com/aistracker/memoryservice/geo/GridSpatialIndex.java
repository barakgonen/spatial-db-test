package com.aistracker.memoryservice.geo;

import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hand-rolled in-memory spatial index: vessels are bucketed into fixed-size
 * lat/lon grid cells. Upsert/remove are O(1); area/radius/nearest queries
 * scan only the covering cells (expanding outward for radius/nearest) and
 * return shipId candidates for the caller to filter/sort precisely.
 *
 * Chosen over a dynamic R-tree library: zero new dependencies, trivial to
 * reason about, and cell counts/occupancy are cheap to expose as metrics.
 * At the vessel counts this benchmark targets (hundreds-to-low-thousands),
 * grid imbalance is not expected to matter; a mutable R-tree (e.g. TinSpin)
 * is the documented fallback if profiling ever shows otherwise.
 */
@Component
public class GridSpatialIndex {

    private static final double CELL_SIZE_DEG = 0.05;

    private record CellKey(int latIdx, int lonIdx) {
    }

    private final ConcurrentHashMap<CellKey, Set<String>> cells = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CellKey> shipCell = new ConcurrentHashMap<>();

    public void upsert(String shipId, double lat, double lon) {
        CellKey newCell = cellKeyFor(lat, lon);
        CellKey oldCell = shipCell.put(shipId, newCell);
        if (oldCell != null && !oldCell.equals(newCell)) {
            removeFromCell(oldCell, shipId);
        }
        cells.computeIfAbsent(newCell, k -> ConcurrentHashMap.newKeySet()).add(shipId);
    }

    public void remove(String shipId) {
        CellKey cell = shipCell.remove(shipId);
        if (cell != null) {
            removeFromCell(cell, shipId);
        }
    }

    private void removeFromCell(CellKey cell, String shipId) {
        Set<String> ships = cells.get(cell);
        if (ships != null) {
            ships.remove(shipId);
            if (ships.isEmpty()) {
                cells.remove(cell, ships);
            }
        }
    }

    public Set<String> shipIdsInArea(double minLat, double minLon, double maxLat, double maxLon) {
        CellKey min = cellKeyFor(minLat, minLon);
        CellKey max = cellKeyFor(maxLat, maxLon);
        Set<String> result = new HashSet<>();
        for (int latIdx = min.latIdx(); latIdx <= max.latIdx(); latIdx++) {
            for (int lonIdx = min.lonIdx(); lonIdx <= max.lonIdx(); lonIdx++) {
                Set<String> ships = cells.get(new CellKey(latIdx, lonIdx));
                if (ships != null) {
                    result.addAll(ships);
                }
            }
        }
        return result;
    }

    /** Expanding-ring scan covering at least {@code radiusKm} plus one cell margin. */
    public Set<String> shipIdsNear(double lat, double lon, double radiusKm) {
        double approxCellKm = CELL_SIZE_DEG * 111.0;
        int ringRadius = (int) Math.ceil(radiusKm / approxCellKm) + 1;
        return shipIdsInRing(lat, lon, ringRadius);
    }

    /** Expands the ring radius until at least {@code minCandidates} shipIds are found, or the whole index is covered. */
    public Set<String> shipIdsExpandingUntil(double lat, double lon, int minCandidates) {
        int ring = 1;
        int maxRing = 1 + (int) Math.ceil(360.0 / CELL_SIZE_DEG);
        Set<String> result;
        do {
            result = shipIdsInRing(lat, lon, ring);
            ring *= 2;
        } while (result.size() < minCandidates && ring < maxRing);
        return result;
    }

    private Set<String> shipIdsInRing(double lat, double lon, int ringRadius) {
        CellKey center = cellKeyFor(lat, lon);
        Set<String> result = new HashSet<>();
        for (int dLat = -ringRadius; dLat <= ringRadius; dLat++) {
            for (int dLon = -ringRadius; dLon <= ringRadius; dLon++) {
                Set<String> ships = cells.get(new CellKey(center.latIdx() + dLat, center.lonIdx() + dLon));
                if (ships != null) {
                    result.addAll(ships);
                }
            }
        }
        return result;
    }

    private CellKey cellKeyFor(double lat, double lon) {
        return new CellKey((int) Math.floor(lat / CELL_SIZE_DEG), (int) Math.floor(lon / CELL_SIZE_DEG));
    }

    public int trackedCount() {
        return shipCell.size();
    }

    public int cellCount() {
        return cells.size();
    }

    public static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        return GeoMath.haversineKm(lat1, lon1, lat2, lon2);
    }

    public static double bearingDeg(double lat1, double lon1, double lat2, double lon2) {
        return GeoMath.bearingDeg(lat1, lon1, lat2, lon2);
    }

    public static boolean isWithinCone(double bearingDeg, double courseDeg, double halfAngleDeg) {
        return GeoMath.isWithinCone(bearingDeg, courseDeg, halfAngleDeg);
    }
}
