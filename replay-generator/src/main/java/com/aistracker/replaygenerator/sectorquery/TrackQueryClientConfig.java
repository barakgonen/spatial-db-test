package com.aistracker.replaygenerator.sectorquery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TrackQueryClientConfig {

    @Bean
    public TrackQueryClient dbTrackQueryClient(@Value("${db-service.base-url}") String baseUrl) {
        return new TrackQueryClient(baseUrl);
    }

    @Bean
    public TrackQueryClient memoryTrackQueryClient(@Value("${memory-service.base-url}") String baseUrl) {
        return new TrackQueryClient(baseUrl);
    }
}
