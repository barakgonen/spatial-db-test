package com.aistracker.interfaceservice.web;

import com.aistracker.common.model.TrackObservation;
import com.aistracker.interfaceservice.kafka.ObservationProducer;
import com.aistracker.interfaceservice.validation.ObservationValidator;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/observations")
public class IngestController {

    private final ObservationValidator validator;
    private final ObservationProducer producer;
    private final Counter ingestedCounter;

    public IngestController(ObservationValidator validator, ObservationProducer producer, MeterRegistry meterRegistry) {
        this.validator = validator;
        this.producer = producer;
        this.ingestedCounter = meterRegistry.counter("observations.ingested");
    }

    @PostMapping
    public ResponseEntity<Void> ingest(@Valid @RequestBody TrackObservation observation) {
        observation.getPipeline().setReceivedAt(Instant.now());
        validator.validate(observation);
        observation.getPipeline().setValidatedAt(Instant.now());
        producer.publish(observation);
        ingestedCounter.increment();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/batch")
    public ResponseEntity<Void> ingestBatch(@RequestBody List<@Valid TrackObservation> observations) {
        for (TrackObservation observation : observations) {
            observation.getPipeline().setReceivedAt(Instant.now());
            validator.validate(observation);
            observation.getPipeline().setValidatedAt(Instant.now());
            producer.publish(observation);
        }
        ingestedCounter.increment(observations.size());
        return ResponseEntity.accepted().build();
    }
}
