package com.aistracker.interfaceservice.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.TrackObservation;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class ObservationProducer {

    private final KafkaTemplate<String, TrackObservation> kafkaTemplate;

    public ObservationProducer(KafkaTemplate<String, TrackObservation> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(TrackObservation observation) {
        observation.getPipeline().setKafkaPublishedAt(Instant.now());
        kafkaTemplate.send(Topics.TRACK_OBSERVATIONS, observation.getShipId(), observation);
    }
}
