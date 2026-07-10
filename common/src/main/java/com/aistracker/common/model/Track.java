package com.aistracker.common.model;

import com.aistracker.common.metrics.PipelineStageTimestamps;

import java.time.Instant;

/** Latest known state of a vessel, as published to the {@code track-updates-*} topics and returned by the REST API. */
public class Track {

    private String shipId;
    private Instant lastUpdate;
    private double latitude;
    private double longitude;
    private Double speed;
    private Double heading;
    private Double course;
    private TrackStatus status;
    private Double confidence;
    private PipelineStageTimestamps pipeline = new PipelineStageTimestamps();

    public Track() {
    }

    public static Track fromObservation(TrackObservation obs) {
        Track track = new Track();
        track.setShipId(obs.getShipId());
        track.setLastUpdate(obs.getTimestamp());
        track.setLatitude(obs.getLatitude());
        track.setLongitude(obs.getLongitude());
        track.setSpeed(obs.getSpeed());
        track.setHeading(obs.getHeading());
        track.setCourse(obs.getHeading());
        track.setStatus(TrackStatus.ACTIVE);
        track.setConfidence(1.0);
        track.setPipeline(obs.getPipeline());
        return track;
    }

    public String getShipId() {
        return shipId;
    }

    public void setShipId(String shipId) {
        this.shipId = shipId;
    }

    public Instant getLastUpdate() {
        return lastUpdate;
    }

    public void setLastUpdate(Instant lastUpdate) {
        this.lastUpdate = lastUpdate;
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

    public Double getCourse() {
        return course;
    }

    public void setCourse(Double course) {
        this.course = course;
    }

    public TrackStatus getStatus() {
        return status;
    }

    public void setStatus(TrackStatus status) {
        this.status = status;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    public PipelineStageTimestamps getPipeline() {
        return pipeline;
    }

    public void setPipeline(PipelineStageTimestamps pipeline) {
        this.pipeline = pipeline;
    }
}
