package com.aistracker.dbservice.sector;

import com.aistracker.common.sector.AbstractSectorSubscriptionController;
import com.aistracker.common.sector.SectorSubscriptionManager;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DbSectorSubscriptionController extends AbstractSectorSubscriptionController {

    private final SectorSubscriptionManager manager;

    public DbSectorSubscriptionController(SectorSubscriptionManager manager) {
        this.manager = manager;
    }

    @Override
    protected SectorSubscriptionManager manager() {
        return manager;
    }
}
