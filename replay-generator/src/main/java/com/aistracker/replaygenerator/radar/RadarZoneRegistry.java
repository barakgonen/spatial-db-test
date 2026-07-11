package com.aistracker.replaygenerator.radar;

import com.aistracker.common.sector.RadarZoneConfig;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The generator's own view of currently-active radar zones - source of
 * truth for where {@link com.aistracker.replaygenerator.simulation.VesselSimulator}
 * instances spawn/roam. Separate from db-service's/memory-service's own
 * registries (which exist purely to run their recurring detection query);
 * this one exists purely to shape traffic generation.
 */
@Component
public class RadarZoneRegistry {

    private final Map<String, RadarZoneConfig> zones = new ConcurrentHashMap<>();

    public void upsert(RadarZoneConfig config) {
        zones.put(config.getName(), config);
    }

    public void remove(String name) {
        zones.remove(name);
    }

    public List<RadarZoneConfig> list() {
        return List.copyOf(zones.values());
    }
}
