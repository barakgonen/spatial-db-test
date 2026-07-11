package com.aistracker.replaygenerator.radar;

import com.aistracker.common.sector.RadarZoneConfig;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/radar-zones")
public class RadarZoneController {

    private final RadarZoneRegistry registry;

    public RadarZoneController(RadarZoneRegistry registry) {
        this.registry = registry;
    }

    @PostMapping
    public RadarZoneConfig upsert(@Valid @RequestBody RadarZoneConfig config) {
        registry.upsert(config);
        return config;
    }

    @DeleteMapping("/{name}")
    public void remove(@PathVariable String name) {
        registry.remove(name);
    }

    @GetMapping
    public List<RadarZoneConfig> list() {
        return registry.list();
    }
}
