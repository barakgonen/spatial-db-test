package com.aistracker.replaygenerator.simulation;

import com.aistracker.common.model.TrackObservation;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulates one vessel moving via simple dead-reckoning with random heading
 * jitter. Roams the default Mediterranean-ish box when no radar zone is
 * active, or stays confined to a circular radar zone (spawns uniformly
 * within it, steers back toward center on reaching the edge) when one is.
 */
public class VesselSimulator {

    private static final double MIN_LAT = 32.0;
    private static final double MAX_LAT = 45.0;
    private static final double MIN_LON = 0.0;
    private static final double MAX_LON = 30.0;

    // Real vessel speeds (5-25 knots) move a few meters per tick - invisible when
    // watching a region-wide map. Scale simulated travel time so motion is
    // actually visible in the UI within a few seconds; not physically realistic.
    private static final double DEMO_SPEED_MULTIPLIER = 60.0;
    private static final double EARTH_RADIUS_KM = 6371.0;

    private final String shipId;
    private double latitude;
    private double longitude;
    private double headingDegrees;
    private double speedKnots;

    // null => roam the default box; non-null => confined to this circular radar zone
    private final Double zoneCenterLat;
    private final Double zoneCenterLon;
    private final Double zoneRadiusKm;

    public VesselSimulator(String shipId) {
        this(shipId, null, null, null);
    }

    public VesselSimulator(String shipId, double zoneCenterLat, double zoneCenterLon, double zoneRadiusKm) {
        this(shipId, (Double) zoneCenterLat, (Double) zoneCenterLon, (Double) zoneRadiusKm);
    }

    private VesselSimulator(String shipId, Double zoneCenterLat, Double zoneCenterLon, Double zoneRadiusKm) {
        this.shipId = shipId;
        this.zoneCenterLat = zoneCenterLat;
        this.zoneCenterLon = zoneCenterLon;
        this.zoneRadiusKm = zoneRadiusKm;

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        if (zoneCenterLat != null) {
            // sqrt(random) gives uniform density across the disc area, not clustered at the center
            double r = zoneRadiusKm * Math.sqrt(rnd.nextDouble());
            double bearing = rnd.nextDouble(0, 360);
            double[] point = destinationPoint(zoneCenterLat, zoneCenterLon, bearing, r);
            this.latitude = point[0];
            this.longitude = point[1];
        } else {
            this.latitude = rnd.nextDouble(MIN_LAT, MAX_LAT);
            this.longitude = rnd.nextDouble(MIN_LON, MAX_LON);
        }
        this.headingDegrees = rnd.nextDouble(0, 360);
        this.speedKnots = rnd.nextDouble(5, 25);
    }

    /** Advances position by one tick (assumed ~1s of simulated travel time) and returns the resulting observation. */
    public TrackObservation tick() {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        headingDegrees = (headingDegrees + rnd.nextDouble(-5, 5) + 360) % 360;

        double distanceDeg = (speedKnots * 1.852 / 3600.0) / 111.0 * DEMO_SPEED_MULTIPLIER;
        double headingRad = Math.toRadians(headingDegrees);
        latitude += Math.cos(headingRad) * distanceDeg;
        longitude += Math.sin(headingRad) * distanceDeg / Math.cos(Math.toRadians(latitude));

        if (zoneCenterLat != null) {
            if (haversineKm(zoneCenterLat, zoneCenterLon, latitude, longitude) > zoneRadiusKm) {
                double inboundBearing = bearingDeg(zoneCenterLat, zoneCenterLon, latitude, longitude);
                double[] clamped = destinationPoint(zoneCenterLat, zoneCenterLon, inboundBearing, zoneRadiusKm);
                latitude = clamped[0];
                longitude = clamped[1];
                headingDegrees = bearingDeg(latitude, longitude, zoneCenterLat, zoneCenterLon);
            }
        } else {
            if (latitude > MAX_LAT || latitude < MIN_LAT) {
                headingDegrees = (180 - headingDegrees + 360) % 360;
                latitude = Math.max(MIN_LAT, Math.min(MAX_LAT, latitude));
            }
            if (longitude > MAX_LON || longitude < MIN_LON) {
                headingDegrees = (360 - headingDegrees) % 360;
                longitude = Math.max(MIN_LON, Math.min(MAX_LON, longitude));
            }
        }

        TrackObservation observation = new TrackObservation();
        observation.setShipId(shipId);
        observation.setTimestamp(Instant.now());
        observation.setLatitude(latitude);
        observation.setLongitude(longitude);
        observation.setSpeed(speedKnots);
        observation.setHeading(headingDegrees);
        observation.setSource("replay-generator");
        return observation;
    }

    private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return EARTH_RADIUS_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static double bearingDeg(double lat1, double lon1, double lat2, double lon2) {
        double lat1Rad = Math.toRadians(lat1);
        double lat2Rad = Math.toRadians(lat2);
        double dLonRad = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dLonRad) * Math.cos(lat2Rad);
        double x = Math.cos(lat1Rad) * Math.sin(lat2Rad) - Math.sin(lat1Rad) * Math.cos(lat2Rad) * Math.cos(dLonRad);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    private static double[] destinationPoint(double lat, double lon, double bearingDeg, double distanceKm) {
        double brng = Math.toRadians(bearingDeg);
        double lat1 = Math.toRadians(lat);
        double lon1 = Math.toRadians(lon);
        double angDist = distanceKm / EARTH_RADIUS_KM;
        double lat2 = Math.asin(Math.sin(lat1) * Math.cos(angDist) + Math.cos(lat1) * Math.sin(angDist) * Math.cos(brng));
        double lon2 = lon1 + Math.atan2(
                Math.sin(brng) * Math.sin(angDist) * Math.cos(lat1),
                Math.cos(angDist) - Math.sin(lat1) * Math.sin(lat2));
        return new double[]{Math.toDegrees(lat2), ((Math.toDegrees(lon2) + 540) % 360) - 180};
    }
}
