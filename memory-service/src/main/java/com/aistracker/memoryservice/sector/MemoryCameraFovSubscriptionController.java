package com.aistracker.memoryservice.sector;

import com.aistracker.common.sector.AbstractCameraFovSubscriptionController;
import com.aistracker.common.sector.CameraFovSubscriptionManager;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemoryCameraFovSubscriptionController extends AbstractCameraFovSubscriptionController {

    private final CameraFovSubscriptionManager manager;

    public MemoryCameraFovSubscriptionController(CameraFovSubscriptionManager manager) {
        this.manager = manager;
    }

    @Override
    protected CameraFovSubscriptionManager manager() {
        return manager;
    }
}
