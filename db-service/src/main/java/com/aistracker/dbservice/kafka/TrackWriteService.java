package com.aistracker.dbservice.kafka;

import com.aistracker.common.model.Track;
import com.aistracker.common.model.TrackObservation;
import com.aistracker.dbservice.persistence.TrackEntity;
import com.aistracker.dbservice.persistence.TrackHistoryEntity;
import com.aistracker.dbservice.persistence.TrackHistoryRepository;
import com.aistracker.dbservice.persistence.TrackRepository;
import com.aistracker.dbservice.redis.RedisTrackCache;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owns the actual Postgres/Redis/websocket-publish writes, in its own bean so
 * {@code @Transactional} applies correctly when {@link ObservationConsumer} calls in
 * (self-invocation on the same bean would bypass Spring's transaction proxy).
 */
@Component
public class TrackWriteService {

    private final TrackRepository trackRepository;
    private final TrackHistoryRepository trackHistoryRepository;
    private final RedisTrackCache redisCache;
    private final TrackUpdatePublisher publisher;
    private final Counter writeCounter;

    public TrackWriteService(TrackRepository trackRepository, TrackHistoryRepository trackHistoryRepository,
                              RedisTrackCache redisCache, TrackUpdatePublisher publisher, MeterRegistry meterRegistry) {
        this.trackRepository = trackRepository;
        this.trackHistoryRepository = trackHistoryRepository;
        this.redisCache = redisCache;
        this.publisher = publisher;
        this.writeCounter = meterRegistry.counter("store.write.operations");
    }

    @Transactional
    public void writeOne(TrackObservation observation) {
        observation.getPipeline().setKafkaConsumedAt(Instant.now());

        trackHistoryRepository.save(TrackHistoryEntity.fromObservation(observation));

        Track track = Track.fromObservation(observation);
        track.getPipeline().setTrackUpdatedAt(Instant.now());

        trackRepository.save(TrackEntity.fromTrack(track));
        track.getPipeline().setGeoUpdatedAt(Instant.now());

        redisCache.put(track);
        publisher.publish(track);
        writeCounter.increment();
    }

    /**
     * One Postgres round trip per repository (batch insert into track_history, batch upsert into
     * tracks) instead of one per observation - the point of db-write-batch. track_history gets a
     * row per observation, unchanged; tracks/Redis/the websocket publish only need the latest
     * observation per shipId in the batch, since any earlier one in the same flush window would
     * have been immediately overwritten by it anyway.
     */
    @Transactional
    public void writeBatch(List<TrackObservation> observations) {
        Instant consumedAt = Instant.now();
        List<TrackHistoryEntity> historyRows = new ArrayList<>(observations.size());
        Map<String, Track> latestByShipId = new LinkedHashMap<>();
        for (TrackObservation observation : observations) {
            observation.getPipeline().setKafkaConsumedAt(consumedAt);
            historyRows.add(TrackHistoryEntity.fromObservation(observation));

            Track track = Track.fromObservation(observation);
            track.getPipeline().setTrackUpdatedAt(consumedAt);
            latestByShipId.put(track.getShipId(), track);
        }

        trackHistoryRepository.saveAll(historyRows);
        trackRepository.saveAll(latestByShipId.values().stream().map(TrackEntity::fromTrack).toList());

        Instant geoUpdatedAt = Instant.now();
        for (Track track : latestByShipId.values()) {
            track.getPipeline().setGeoUpdatedAt(geoUpdatedAt);
            redisCache.put(track);
            publisher.publish(track);
        }
        writeCounter.increment();
    }
}
