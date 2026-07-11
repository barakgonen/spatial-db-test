package com.aistracker.memoryservice.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.Track;
import com.aistracker.common.model.TrackObservation;
import com.aistracker.memoryservice.geo.GridSpatialIndex;
import com.aistracker.memoryservice.replay.ReplayState;
import com.aistracker.memoryservice.store.TrackStore;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Always replays {@code track-observations} from the beginning on every
 * partition (re)assignment - including the very first assignment after a
 * (re)start - so memory-service's in-memory state is fully rebuilt from
 * Kafka rather than relying on any persisted snapshot. Readiness is tracked
 * by comparing consumed offsets against the log-end-offset captured at
 * assignment time, via {@link ReplayState}.
 */
@Component
public class ObservationConsumer implements ConsumerSeekAware {

    private static final Logger log = LoggerFactory.getLogger(ObservationConsumer.class);

    private final TrackStore store;
    private final GridSpatialIndex index;
    private final TrackUpdatePublisher publisher;
    private final ReplayState replayState;
    private final KafkaAdmin kafkaAdmin;

    private final Map<Integer, Long> targetEndOffsets = new ConcurrentHashMap<>();
    private final Map<Integer, Boolean> caughtUpPartitions = new ConcurrentHashMap<>();
    private volatile int assignedPartitionCount = 0;
    private final Counter writeCounter;

    public ObservationConsumer(TrackStore store, GridSpatialIndex index, TrackUpdatePublisher publisher,
                                ReplayState replayState, KafkaAdmin kafkaAdmin, MeterRegistry meterRegistry) {
        this.store = store;
        this.index = index;
        this.publisher = publisher;
        this.replayState = replayState;
        this.kafkaAdmin = kafkaAdmin;
        meterRegistry.gauge("memory.store.size", store, TrackStore::size);
        meterRegistry.gauge("memory.spatial_index.tracked", index, GridSpatialIndex::trackedCount);
        meterRegistry.gauge("memory.spatial_index.cells", index, GridSpatialIndex::cellCount);
        meterRegistry.gauge("memory.replay.rebuild_duration_ms", replayState, s -> s.rebuildDuration().toMillis());
        this.writeCounter = meterRegistry.counter("store.write.operations");
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments, ConsumerSeekCallback callback) {
        log.info("Partitions assigned: {} - replaying track-observations from the beginning", assignments.keySet());
        replayState.markReplaying();
        targetEndOffsets.clear();
        caughtUpPartitions.clear();
        assignedPartitionCount = assignments.size();

        callback.seekToBeginning(assignments.keySet());
        captureEndOffsetsAndCheckEmpty(assignments.keySet());
    }

    private void captureEndOffsetsAndCheckEmpty(java.util.Set<TopicPartition> partitions) {
        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            Map<TopicPartition, OffsetSpec> spec = partitions.stream()
                    .collect(Collectors.toMap(tp -> tp, tp -> OffsetSpec.latest()));
            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> result =
                    admin.listOffsets(spec).all().get(15, TimeUnit.SECONDS);

            for (TopicPartition tp : partitions) {
                long endOffset = result.get(tp).offset();
                if (endOffset == 0) {
                    caughtUpPartitions.put(tp.partition(), true);
                } else {
                    targetEndOffsets.put(tp.partition(), endOffset - 1);
                }
            }
            maybeMarkReady();
        } catch (Exception e) {
            log.warn("Could not determine end offsets for replay readiness tracking; marking ready immediately", e);
            replayState.markReady();
        }
    }

    @KafkaListener(topics = Topics.TRACK_OBSERVATIONS, groupId = "memory-service-rebuild")
    public void onObservation(ConsumerRecord<String, TrackObservation> record) {
        TrackObservation observation = record.value();
        observation.getPipeline().setKafkaConsumedAt(Instant.now());

        Track track = Track.fromObservation(observation);
        track.getPipeline().setTrackUpdatedAt(Instant.now());

        store.upsert(track);
        index.upsert(track.getShipId(), track.getLatitude(), track.getLongitude());
        track.getPipeline().setGeoUpdatedAt(Instant.now());

        publisher.publish(track);
        writeCounter.increment();

        checkReplayProgress(record.partition(), record.offset());
    }

    private void checkReplayProgress(int partition, long offset) {
        if (replayState.isReady()) {
            return;
        }
        Long target = targetEndOffsets.get(partition);
        if (target != null && offset >= target) {
            caughtUpPartitions.put(partition, true);
        }
        maybeMarkReady();
    }

    private void maybeMarkReady() {
        if (assignedPartitionCount > 0 && caughtUpPartitions.size() >= assignedPartitionCount) {
            replayState.markReady();
            log.info("Replay complete, cache rebuilt in {}", replayState.rebuildDuration());
        }
    }
}
