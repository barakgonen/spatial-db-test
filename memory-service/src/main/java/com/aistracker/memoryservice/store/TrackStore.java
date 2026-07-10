package com.aistracker.memoryservice.store;

import com.aistracker.common.model.Track;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Authoritative in-memory current-state store; the spatial index only holds shipId candidates back-referencing this. */
@Component
public class TrackStore {

    private final ConcurrentHashMap<String, Track> tracks = new ConcurrentHashMap<>();

    public void upsert(Track track) {
        tracks.put(track.getShipId(), track);
    }

    public Optional<Track> getById(String shipId) {
        return Optional.ofNullable(tracks.get(shipId));
    }

    public List<Track> getAll() {
        return new ArrayList<>(tracks.values());
    }

    public int size() {
        return tracks.size();
    }
}
