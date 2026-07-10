package com.aistracker.memoryservice.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.Track;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class TrackUpdatePublisher {

    private final KafkaTemplate<String, Track> kafkaTemplate;

    public TrackUpdatePublisher(KafkaTemplate<String, Track> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(Track track) {
        kafkaTemplate.send(Topics.TRACK_UPDATES_MEMORY, track.getShipId(), track);
    }
}
