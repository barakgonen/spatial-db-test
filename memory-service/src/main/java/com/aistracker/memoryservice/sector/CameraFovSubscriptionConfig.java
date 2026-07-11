package com.aistracker.memoryservice.sector;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.query.TrackQueryService;
import com.aistracker.common.sector.CameraFovResultMessage;
import com.aistracker.common.sector.CameraFovSubscriptionManager;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;

@Configuration
public class CameraFovSubscriptionConfig {

    @Bean
    public CameraFovSubscriptionManager cameraFovSubscriptionManager(TrackQueryService queryService,
                                                                       KafkaTemplate<String, CameraFovResultMessage> kafkaTemplate,
                                                                       MeterRegistry meterRegistry) {
        return new CameraFovSubscriptionManager("memory", queryService,
                message -> kafkaTemplate.send(Topics.CAMERA_FOV_RESULTS_MEMORY, message.getCamera().getName(), message),
                meterRegistry);
    }
}
