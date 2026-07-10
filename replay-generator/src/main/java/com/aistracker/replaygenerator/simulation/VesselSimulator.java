package com.aistracker.replaygenerator.simulation;

import com.aistracker.common.model.TrackObservation;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

/** Simulates one vessel moving via simple dead-reckoning with random heading jitter, inside a bounding box. */
public class VesselSimulator {

    // Mediterranean-ish bounding box, for a realistic-looking demo map.
    private static final double MIN_LAT = 32.0;
    private static final double MAX_LAT = 45.0;
    private static final double MIN_LON = 0.0;
    private static final double MAX_LON = 30.0;

    // Real vessel speeds (5-25 knots) move a few meters per tick - invisible when
    // watching a region-wide map. Scale simulated travel time so motion is
    // actually visible in the UI within a few seconds; not physically realistic.
    private static final double DEMO_SPEED_MULTIPLIER = 60.0;

    private final String shipId;
    private double latitude;
    private double longitude;
    private double headingDegrees;
    private double speedKnots;

    public VesselSimulator(String shipId) {
        this.shipId = shipId;
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        this.latitude = rnd.nextDouble(MIN_LAT, MAX_LAT);
        this.longitude = rnd.nextDouble(MIN_LON, MAX_LON);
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

        if (latitude > MAX_LAT || latitude < MIN_LAT) {
            headingDegrees = (180 - headingDegrees + 360) % 360;
            latitude = Math.max(MIN_LAT, Math.min(MAX_LAT, latitude));
        }
        if (longitude > MAX_LON || longitude < MIN_LON) {
            headingDegrees = (360 - headingDegrees) % 360;
            longitude = Math.max(MIN_LON, Math.min(MAX_LON, longitude));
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
}
