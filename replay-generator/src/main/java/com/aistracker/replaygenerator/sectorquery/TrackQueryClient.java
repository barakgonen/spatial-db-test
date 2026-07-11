package com.aistracker.replaygenerator.sectorquery;

import org.springframework.web.client.RestClient;

import java.util.List;

/** Thin client around a backend's GET /tracks/in-area, used to measure real end-to-end query latency (network + server). */
public class TrackQueryClient {

    private final RestClient restClient;

    public TrackQueryClient(String baseUrl) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    /** Returns the number of tracks the backend reports inside the sector. */
    public int queryInArea(double minLat, double minLon, double maxLat, double maxLon) {
        List<?> result = restClient.get()
                .uri(uriBuilder -> uriBuilder.path("/tracks/in-area")
                        .queryParam("minLat", minLat)
                        .queryParam("minLon", minLon)
                        .queryParam("maxLat", maxLat)
                        .queryParam("maxLon", maxLon)
                        .build())
                .retrieve()
                .body(List.class);
        return result == null ? 0 : result.size();
    }
}
