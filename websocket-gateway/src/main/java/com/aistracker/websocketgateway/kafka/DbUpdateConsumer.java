package com.aistracker.websocketgateway.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.Track;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class DbUpdateConsumer {

    private final SimpMessagingTemplate messagingTemplate;
    private final Counter sentCounter;

    public DbUpdateConsumer(SimpMessagingTemplate messagingTemplate, MeterRegistry meterRegistry) {
        this.messagingTemplate = messagingTemplate;
        this.sentCounter = meterRegistry.counter("websocket.messages.sent", "architecture", "db");
    }

    @KafkaListener(topics = Topics.TRACK_UPDATES_DB, groupId = "websocket-gateway-db")
    public void onUpdate(Track track) {
        track.getPipeline().setWebsocketSentAt(Instant.now());
        messagingTemplate.convertAndSend("/topic/tracks/db", track);
        sentCounter.increment();
    }
}
