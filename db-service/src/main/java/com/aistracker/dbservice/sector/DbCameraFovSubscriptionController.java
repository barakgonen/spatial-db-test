package com.aistracker.dbservice.sector;

import com.aistracker.common.sector.AbstractCameraFovSubscriptionController;
import com.aistracker.common.sector.CameraFovSubscriptionManager;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DbCameraFovSubscriptionController extends AbstractCameraFovSubscriptionController {

    private final CameraFovSubscriptionManager manager;

    public DbCameraFovSubscriptionController(CameraFovSubscriptionManager manager) {
        this.manager = manager;
    }

    @Override
    protected CameraFovSubscriptionManager manager() {
        return manager;
    }
}
