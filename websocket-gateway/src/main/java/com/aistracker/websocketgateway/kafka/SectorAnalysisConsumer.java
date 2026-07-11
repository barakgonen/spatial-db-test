package com.aistracker.websocketgateway.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.SectorQueryAnalysis;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class SectorAnalysisConsumer {

    private final SimpMessagingTemplate messagingTemplate;

    public SectorAnalysisConsumer(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @KafkaListener(topics = Topics.SECTOR_QUERY_ANALYSIS, groupId = "websocket-gateway-sector-analysis",
            containerFactory = "sectorAnalysisKafkaListenerContainerFactory")
    public void onAnalysis(SectorQueryAnalysis analysis) {
        messagingTemplate.convertAndSend("/topic/sector-analysis", analysis);
    }
}
