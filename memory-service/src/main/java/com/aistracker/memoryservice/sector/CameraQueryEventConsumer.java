package com.aistracker.memoryservice.sector;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.Track;
import com.aistracker.common.query.TrackQueryService;
import com.aistracker.common.sector.CameraFovResultMessage;
import com.aistracker.common.sector.CameraQueryEvent;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Reacts to query-manager's shared camera query events instead of running its own independent
 * schedule - both db-service and memory-service now query in response to the *same* event, so
 * query-results-manager can correlate their replies by {@code eventId} exactly, not just by
 * "whatever's latest from each side."
 */
@Component
public class CameraQueryEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(CameraQueryEventConsumer.class);

    private final TrackQueryService queryService;
    private final KafkaTemplate<String, CameraFovResultMessage> kafkaTemplate;
    private final MeterRegistry meterRegistry;

    public CameraQueryEventConsumer(TrackQueryService queryService, KafkaTemplate<String, CameraFovResultMessage> kafkaTemplate,
                                     MeterRegistry meterRegistry) {
        this.queryService = queryService;
        this.kafkaTemplate = kafkaTemplate;
        this.meterRegistry = meterRegistry;
    }

    @KafkaListener(topics = Topics.CAMERA_QUERY_EVENTS, containerFactory = "cameraQueryEventKafkaListenerContainerFactory")
    public void onQueryEvent(CameraQueryEvent event) {
        Timer.Sample sample = Timer.start();
        Instant queryStartTime = Instant.now();
        List<Track> tracks = queryService.inFieldOfView(event.getCameraLat(), event.getCameraLon(),
                event.getEffectiveCourseDeg(), event.getHalfAngleDeg(), event.getMaxRangeKm());
        Instant queryEndTime = Instant.now();
        sample.stop(meterRegistry.timer("camera_fov_subscription_query_seconds", "camera", event.getCameraName()));
        meterRegistry.counter("store.query.operations", "operation", "cameraFov").increment();

        CameraFovResultMessage message = new CameraFovResultMessage();
        message.setArchitecture("memory");
        message.setEventId(event.getEventId());
        message.setCameraName(event.getCameraName());
        message.setCameraLat(event.getCameraLat());
        message.setCameraLon(event.getCameraLon());
        message.setEffectiveCourseDeg(event.getEffectiveCourseDeg());
        message.setHalfAngleDeg(event.getHalfAngleDeg());
        message.setMaxRangeKm(event.getMaxRangeKm());
        message.setQueryStartTime(queryStartTime);
        message.setQueryEndTime(queryEndTime);
        message.setTargetIds(tracks.stream().map(Track::getShipId).toList());
        message.setTargetCount(tracks.size());

        try {
            kafkaTemplate.send(Topics.CAMERA_FOV_RESULTS_MEMORY, event.getCameraName(), message);
        } catch (Exception e) {
            log.warn("failed to publish camera FOV result for '{}' event #{}: {}", event.getCameraName(), event.getEventId(), e.getMessage());
        }
    }
}
