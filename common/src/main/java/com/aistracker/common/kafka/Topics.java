package com.aistracker.common.kafka;

public final class Topics {

    public static final String TRACK_OBSERVATIONS = "track-observations";
    public static final String TRACK_UPDATES_DB = "track-updates-db";
    public static final String TRACK_UPDATES_MEMORY = "track-updates-memory";

    public static final String CAMERA_QUERY_EVENTS = "camera-query-events";
    public static final String CAMERA_FOV_RESULTS_DB = "camera-fov-results-db";
    public static final String CAMERA_FOV_RESULTS_MEMORY = "camera-fov-results-memory";
    public static final String CAMERA_FOV_ANALYSIS = "camera-fov-analysis";

    private Topics() {
    }
}
