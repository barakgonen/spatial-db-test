package com.aistracker.dbservice.sector;

import com.aistracker.common.sector.AbstractRadarZoneController;
import com.aistracker.common.sector.RadarZoneSubscriptionManager;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DbRadarZoneController extends AbstractRadarZoneController {

    private final RadarZoneSubscriptionManager manager;

    public DbRadarZoneController(RadarZoneSubscriptionManager manager) {
        this.manager = manager;
    }

    @Override
    protected RadarZoneSubscriptionManager manager() {
        return manager;
    }
}
