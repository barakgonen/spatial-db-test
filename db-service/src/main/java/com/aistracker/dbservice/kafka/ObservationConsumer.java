package com.aistracker.dbservice.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.Track;
import com.aistracker.common.model.TrackObservation;
import com.aistracker.dbservice.persistence.TrackEntity;
import com.aistracker.dbservice.persistence.TrackHistoryEntity;
import com.aistracker.dbservice.persistence.TrackHistoryRepository;
import com.aistracker.dbservice.persistence.TrackRepository;
import com.aistracker.dbservice.redis.RedisTrackCache;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Durable consumer group (default committed-offset semantics): db-service
 * recovers state from Postgres/Redis on restart, it never needs to replay
 * Kafka - that behavior is exclusive to memory-service.
 */
@Component
public class ObservationConsumer {

    private final TrackRepository trackRepository;
    private final TrackHistoryRepository trackHistoryRepository;
    private final RedisTrackCache redisCache;
    private final TrackUpdatePublisher publisher;

    public ObservationConsumer(TrackRepository trackRepository, TrackHistoryRepository trackHistoryRepository,
                                RedisTrackCache redisCache, TrackUpdatePublisher publisher) {
        this.trackRepository = trackRepository;
        this.trackHistoryRepository = trackHistoryRepository;
        this.redisCache = redisCache;
        this.publisher = publisher;
    }

    @KafkaListener(topics = Topics.TRACK_OBSERVATIONS, groupId = "db-service")
    @Transactional
    public void onObservation(TrackObservation observation) {
        observation.getPipeline().setKafkaConsumedAt(Instant.now());

        trackHistoryRepository.save(TrackHistoryEntity.fromObservation(observation));

        Track track = Track.fromObservation(observation);
        track.getPipeline().setTrackUpdatedAt(Instant.now());

        trackRepository.save(TrackEntity.fromTrack(track));
        track.getPipeline().setGeoUpdatedAt(Instant.now());

        redisCache.put(track);
        publisher.publish(track);
    }
}
