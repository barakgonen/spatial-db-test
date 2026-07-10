package com.aistracker.dbservice.persistence;

import com.aistracker.common.model.TrackObservation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "track_history")
public class TrackHistoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ship_id", nullable = false)
    private String shipId;

    @Column(name = "ts", nullable = false)
    private Instant ts;

    private double latitude;
    private double longitude;
    private Double speed;
    private Double heading;
    private String source;

    public TrackHistoryEntity() {
    }

    public static TrackHistoryEntity fromObservation(TrackObservation observation) {
        TrackHistoryEntity entity = new TrackHistoryEntity();
        entity.setShipId(observation.getShipId());
        entity.setTs(observation.getTimestamp());
        entity.setLatitude(observation.getLatitude());
        entity.setLongitude(observation.getLongitude());
        entity.setSpeed(observation.getSpeed());
        entity.setHeading(observation.getHeading());
        entity.setSource(observation.getSource());
        return entity;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getShipId() {
        return shipId;
    }

    public void setShipId(String shipId) {
        this.shipId = shipId;
    }

    public Instant getTs() {
        return ts;
    }

    public void setTs(Instant ts) {
        this.ts = ts;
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
}
