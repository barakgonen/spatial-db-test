package com.aistracker.memoryservice.sector;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.query.TrackQueryService;
import com.aistracker.common.sector.QueryResultMessage;
import com.aistracker.common.sector.SectorSubscriptionManager;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;

@Configuration
public class SectorSubscriptionConfig {

    @Bean
    public SectorSubscriptionManager sectorSubscriptionManager(TrackQueryService queryService,
                                                                 KafkaTemplate<String, QueryResultMessage> kafkaTemplate,
                                                                 MeterRegistry meterRegistry) {
        return new SectorSubscriptionManager("memory", queryService,
                message -> kafkaTemplate.send(Topics.SECTOR_QUERY_RESULTS_MEMORY, message.getSector().getName(), message),
                meterRegistry);
    }
}
