package com.aistracker.memoryservice.sector;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.query.TrackQueryService;
import com.aistracker.common.sector.RadarZoneResultMessage;
import com.aistracker.common.sector.RadarZoneSubscriptionManager;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;

@Configuration
public class RadarZoneSubscriptionConfig {

    @Bean
    public RadarZoneSubscriptionManager radarZoneSubscriptionManager(TrackQueryService queryService,
                                                                       KafkaTemplate<String, RadarZoneResultMessage> kafkaTemplate,
                                                                       MeterRegistry meterRegistry) {
        return new RadarZoneSubscriptionManager("memory", queryService,
                message -> kafkaTemplate.send(Topics.RADAR_ZONE_RESULTS_MEMORY, message.getZone().getName(), message),
                meterRegistry);
    }
}
