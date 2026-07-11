package com.aistracker.websocketgateway.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.RadarZoneAnalysis;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class RadarZoneAnalysisConsumer {

    private final SimpMessagingTemplate messagingTemplate;

    public RadarZoneAnalysisConsumer(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @KafkaListener(topics = Topics.RADAR_ZONE_ANALYSIS, groupId = "websocket-gateway-radar-zone-analysis",
            containerFactory = "radarZoneAnalysisKafkaListenerContainerFactory")
    public void onAnalysis(RadarZoneAnalysis analysis) {
        messagingTemplate.convertAndSend("/topic/radar-zone-analysis", analysis);
    }
}
