package com.aistracker.common.sector;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

/** Identical multi-zone REST control surface on both architectures. */
@RequestMapping("/radar-zones")
public abstract class AbstractRadarZoneController {

    protected abstract RadarZoneSubscriptionManager manager();

    @PostMapping
    public RadarZoneConfig upsert(@Valid @RequestBody RadarZoneConfig config) {
        return manager().upsertZone(config);
    }

    @DeleteMapping("/{name}")
    public void remove(@PathVariable String name) {
        manager().removeZone(name);
    }

    @GetMapping
    public List<RadarZoneConfig> list() {
        return manager().listZones();
    }
}
