package com.aistracker.common.sector;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

/** Identical multi-camera REST control surface on both architectures - mirrors {@link AbstractRadarZoneController}. */
@RequestMapping("/camera-fov-subscription")
public abstract class AbstractCameraFovSubscriptionController {

    protected abstract CameraFovSubscriptionManager manager();

    @PostMapping
    public CameraFovConfig upsert(@Valid @RequestBody CameraFovConfig config) {
        return manager().upsertCamera(config);
    }

    @DeleteMapping("/{name}")
    public void remove(@PathVariable String name) {
        manager().removeCamera(name);
    }

    @GetMapping
    public List<CameraFovConfig> list() {
        return manager().listCameras();
    }
}
