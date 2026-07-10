package com.aistracker.replaygenerator.client;

import com.aistracker.common.model.TrackObservation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
public class InterfaceServiceClient {

    private static final Logger log = LoggerFactory.getLogger(InterfaceServiceClient.class);

    private final RestClient restClient;

    public InterfaceServiceClient(@Value("${interface-service.base-url}") String baseUrl) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
    }

    public void sendBatch(List<TrackObservation> observations) {
        try {
            restClient.post()
                    .uri("/observations/batch")
                    .body(observations)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("Failed to post observation batch to interface-service: {}", e.getMessage());
        }
    }
}
