package com.aistracker.common.model;

import com.aistracker.common.metrics.PipelineStageTimestamps;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** Raw normalized vessel position report, as published to the {@code track-observations} topic. */
public class TrackObservation {

    @NotBlank
    private String shipId;

    @NotNull
    private Instant timestamp;

    @DecimalMin("-90.0")
    @DecimalMax("90.0")
    private double latitude;

    @DecimalMin("-180.0")
    @DecimalMax("180.0")
    private double longitude;

    private Double speed;

    private Double heading;

    private String source;

    private PipelineStageTimestamps pipeline = new PipelineStageTimestamps();

    public TrackObservation() {
    }

    public String getShipId() {
        return shipId;
    }

    public void setShipId(String shipId) {
        this.shipId = shipId;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public Double getSpeed() {
        return speed;
    }

    public void setSpeed(Double speed) {
        this.speed = speed;
    }

    public Double getHeading() {
        return heading;
    }

    public void setHeading(Double heading) {
        this.heading = heading;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public PipelineStageTimestamps getPipeline() {
        return pipeline;
    }

    public void setPipeline(PipelineStageTimestamps pipeline) {
        this.pipeline = pipeline;
    }
}
