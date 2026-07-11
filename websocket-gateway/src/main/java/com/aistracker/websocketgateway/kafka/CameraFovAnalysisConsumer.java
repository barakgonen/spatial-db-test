package com.aistracker.websocketgateway.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.sector.CameraFovAnalysis;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class CameraFovAnalysisConsumer {

    private final SimpMessagingTemplate messagingTemplate;

    public CameraFovAnalysisConsumer(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    @KafkaListener(topics = Topics.CAMERA_FOV_ANALYSIS, groupId = "websocket-gateway-camera-fov-analysis",
            containerFactory = "cameraFovAnalysisKafkaListenerContainerFactory")
    public void onAnalysis(CameraFovAnalysis analysis) {
        messagingTemplate.convertAndSend("/topic/camera-fov-analysis", analysis);
    }
}
