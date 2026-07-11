package com.aistracker.dbservice.kafka;

import com.aistracker.common.kafka.Topics;
import com.aistracker.common.model.TrackObservation;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Durable consumer group (default committed-offset semantics): db-service recovers state from
 * Postgres/Redis on restart, it never needs to replay Kafka - that behavior is exclusive to
 * memory-service.
 *
 * <p>When {@code db-write-batch.enabled} is off (the default), every observation is written and
 * acknowledged immediately, exactly like before batching existed. When on, observations are
 * buffered in memory and flushed as one batch either every {@code interval-millis} or once
 * {@code max-size} accumulates, whichever comes first - trading a small, bounded staleness window
 * on tracks/Redis/the live map for far fewer Postgres round trips under load.
 */
@Component
public class ObservationConsumer {

    private static final Logger log = LoggerFactory.getLogger(ObservationConsumer.class);

    private final TrackWriteService writeService;
    private final boolean batchEnabled;
    private final int maxBatchSize;
    private final ScheduledExecutorService scheduler;

    private final Object bufferLock = new Object();
    private final List<TrackObservation> buffer = new ArrayList<>();
    private final List<Acknowledgment> pendingAcks = new ArrayList<>();

    public ObservationConsumer(TrackWriteService writeService,
                                @Value("${db-write-batch.enabled:false}") boolean batchEnabled,
                                @Value("${db-write-batch.interval-millis:100}") long intervalMillis,
                                @Value("${db-write-batch.max-size:500}") int maxBatchSize) {
        this.writeService = writeService;
        this.batchEnabled = batchEnabled;
        this.maxBatchSize = maxBatchSize;
        if (batchEnabled) {
            scheduler = Executors.newSingleThreadScheduledExecutor();
            scheduler.scheduleAtFixedRate(this::flush, intervalMillis, intervalMillis, TimeUnit.MILLISECONDS);
            log.info("db-write-batch enabled: flushing every {}ms or {} observations, whichever first", intervalMillis, maxBatchSize);
        } else {
            scheduler = null;
        }
    }

    @KafkaListener(topics = Topics.TRACK_OBSERVATIONS, groupId = "db-service", containerFactory = "observationConsumerContainerFactory")
    public void onObservation(TrackObservation observation, Acknowledgment ack) {
        if (!batchEnabled) {
            writeService.writeOne(observation);
            ack.acknowledge();
            return;
        }

        boolean shouldFlushNow;
        synchronized (bufferLock) {
            buffer.add(observation);
            pendingAcks.add(ack);
            shouldFlushNow = buffer.size() >= maxBatchSize;
        }
        if (shouldFlushNow) {
            flush();
        }
    }

    private void flush() {
        List<TrackObservation> batch;
        Acknowledgment lastAck;
        synchronized (bufferLock) {
            if (buffer.isEmpty()) {
                return;
            }
            batch = new ArrayList<>(buffer);
            lastAck = pendingAcks.get(pendingAcks.size() - 1);
            buffer.clear();
            pendingAcks.clear();
        }
        writeService.writeBatch(batch);
        // MANUAL ack mode commits up to and including whichever offset is acknowledged per
        // partition - acknowledging only the last record in the batch is enough to commit all of
        // them, since they were consumed and are being flushed in offset order.
        lastAck.acknowledge();
    }

    @PreDestroy
    public void shutdown() {
        if (scheduler != null) {
            scheduler.shutdown();
            flush();
        }
    }
}
