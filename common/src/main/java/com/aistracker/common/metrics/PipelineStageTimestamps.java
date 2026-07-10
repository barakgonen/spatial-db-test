package com.aistracker.common.metrics;

import java.time.Instant;

/**
 * Carried on TrackObservation/Track through the pipeline so each stage can
 * stamp its own arrival time and downstream code can derive stage-to-stage
 * latency (received -> validated -> kafkaPublished -> kafkaConsumed ->
 * trackUpdated -> geoUpdated -> websocketSent).
 */
public class PipelineStageTimestamps {

    private Instant receivedAt;
    private Instant validatedAt;
    private Instant kafkaPublishedAt;
    private Instant kafkaConsumedAt;
    private Instant trackUpdatedAt;
    private Instant geoUpdatedAt;
    private Instant websocketSentAt;

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public Instant getValidatedAt() {
        return validatedAt;
    }

    public void setValidatedAt(Instant validatedAt) {
        this.validatedAt = validatedAt;
    }

    public Instant getKafkaPublishedAt() {
        return kafkaPublishedAt;
    }

    public void setKafkaPublishedAt(Instant kafkaPublishedAt) {
        this.kafkaPublishedAt = kafkaPublishedAt;
    }

    public Instant getKafkaConsumedAt() {
        return kafkaConsumedAt;
    }

    public void setKafkaConsumedAt(Instant kafkaConsumedAt) {
        this.kafkaConsumedAt = kafkaConsumedAt;
    }

    public Instant getTrackUpdatedAt() {
        return trackUpdatedAt;
    }

    public void setTrackUpdatedAt(Instant trackUpdatedAt) {
        this.trackUpdatedAt = trackUpdatedAt;
    }

    public Instant getGeoUpdatedAt() {
        return geoUpdatedAt;
    }

    public void setGeoUpdatedAt(Instant geoUpdatedAt) {
        this.geoUpdatedAt = geoUpdatedAt;
    }

    public Instant getWebsocketSentAt() {
        return websocketSentAt;
    }

    public void setWebsocketSentAt(Instant websocketSentAt) {
        this.websocketSentAt = websocketSentAt;
    }
}
