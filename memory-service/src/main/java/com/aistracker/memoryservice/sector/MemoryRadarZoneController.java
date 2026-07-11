package com.aistracker.memoryservice.sector;

import com.aistracker.common.sector.AbstractRadarZoneController;
import com.aistracker.common.sector.RadarZoneSubscriptionManager;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemoryRadarZoneController extends AbstractRadarZoneController {

    private final RadarZoneSubscriptionManager manager;

    public MemoryRadarZoneController(RadarZoneSubscriptionManager manager) {
        this.manager = manager;
    }

    @Override
    protected RadarZoneSubscriptionManager manager() {
        return manager;
    }
}
