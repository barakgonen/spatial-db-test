package com.aistracker.dbservice.persistence;

import com.aistracker.common.model.Track;
import com.aistracker.common.model.TrackStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Maps to the {@code tracks} table's plain columns only; the {@code geom}
 * geography column is maintained by a DB trigger (see V1__init.sql) from
 * latitude/longitude on every insert/update, so JPA never has to model it.
 */
@Entity
@Table(name = "tracks")
public class TrackEntity {

    @Id
    @Column(name = "ship_id")
    private String shipId;

    @Column(name = "last_update", nullable = false)
    private Instant lastUpdate;

    private double latitude;
    private double longitude;
    private Double speed;
    private Double heading;
    private Double course;

    @Enumerated(EnumType.STRING)
    private TrackStatus status;

    private Double confidence;

    public TrackEntity() {
    }

    public static TrackEntity fromTrack(Track track) {
        TrackEntity entity = new TrackEntity();
        entity.setShipId(track.getShipId());
        entity.setLastUpdate(track.getLastUpdate());
        entity.setLatitude(track.getLatitude());
        entity.setLongitude(track.getLongitude());
        entity.setSpeed(track.getSpeed());
        entity.setHeading(track.getHeading());
        entity.setCourse(track.getCourse());
        entity.setStatus(track.getStatus());
        entity.setConfidence(track.getConfidence());
        return entity;
    }

    public Track toTrack() {
        Track track = new Track();
        track.setShipId(shipId);
        track.setLastUpdate(lastUpdate);
        track.setLatitude(latitude);
        track.setLongitude(longitude);
        track.setSpeed(speed);
        track.setHeading(heading);
        track.setCourse(course);
        track.setStatus(status);
        track.setConfidence(confidence);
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
}
