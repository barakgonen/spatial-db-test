package com.aistracker.replaygenerator.radar;

import com.aistracker.common.sector.RadarZoneConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Forwards radar zone definitions to db-service's and memory-service's own /radar-zones endpoints, so their recurring detection queries start/stop/update in lockstep with the generator's own zone registry. */
@Component
public class RadarZoneForwarder {

    private static final Logger log = LoggerFactory.getLogger(RadarZoneForwarder.class);

    private final RestClient dbClient;
    private final RestClient memoryClient;

    public RadarZoneForwarder(@Value("${db-service.base-url}") String dbBaseUrl,
                               @Value("${memory-service.base-url}") String memoryBaseUrl) {
        this.dbClient = RestClient.builder().baseUrl(dbBaseUrl).build();
        this.memoryClient = RestClient.builder().baseUrl(memoryBaseUrl).build();
    }

    public void upsert(RadarZoneConfig config) {
        forward("db", () -> dbClient.post().uri("/radar-zones").body(config).retrieve().toBodilessEntity());
        forward("memory", () -> memoryClient.post().uri("/radar-zones").body(config).retrieve().toBodilessEntity());
    }

    public void remove(String name) {
        forward("db", () -> dbClient.delete().uri("/radar-zones/{name}", name).retrieve().toBodilessEntity());
        forward("memory", () -> memoryClient.delete().uri("/radar-zones/{name}", name).retrieve().toBodilessEntity());
    }

    private void forward(String architecture, Runnable call) {
        try {
            call.run();
        } catch (Exception e) {
            log.warn("Failed to forward radar zone change to {}: {}", architecture, e.getMessage());
        }
    }
}
