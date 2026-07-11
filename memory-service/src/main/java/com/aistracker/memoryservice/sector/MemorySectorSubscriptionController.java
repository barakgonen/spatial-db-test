package com.aistracker.memoryservice.sector;

import com.aistracker.common.sector.AbstractSectorSubscriptionController;
import com.aistracker.common.sector.SectorSubscriptionManager;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemorySectorSubscriptionController extends AbstractSectorSubscriptionController {

    private final SectorSubscriptionManager manager;

    public MemorySectorSubscriptionController(SectorSubscriptionManager manager) {
        this.manager = manager;
    }

    @Override
    protected SectorSubscriptionManager manager() {
        return manager;
    }
}
