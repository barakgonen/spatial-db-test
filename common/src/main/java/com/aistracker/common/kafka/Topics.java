package com.aistracker.common.kafka;

public final class Topics {

    public static final String TRACK_OBSERVATIONS = "track-observations";
    public static final String TRACK_UPDATES_DB = "track-updates-db";
    public static final String TRACK_UPDATES_MEMORY = "track-updates-memory";

    public static final String SECTOR_QUERY_RESULTS_DB = "sector-query-results-db";
    public static final String SECTOR_QUERY_RESULTS_MEMORY = "sector-query-results-memory";
    public static final String SECTOR_QUERY_ANALYSIS = "sector-query-analysis";

    private Topics() {
    }
}
