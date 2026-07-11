package com.aistracker.querymanager.camera;

import com.aistracker.common.sector.CameraFovConfig;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Single source of truth for camera definitions - previously the UI POSTed each camera to both
 * db-service and memory-service separately, duplicating the definition; now there's exactly one
 * place a camera is registered, and both backends learn about queries reactively via Kafka.
 */
@RestController
@RequestMapping("/camera-fov-subscription")
public class CameraQuerySubscriptionController {

    private final CameraQueryRegistry registry;

    public CameraQuerySubscriptionController(CameraQueryRegistry registry) {
        this.registry = registry;
    }

    @PostMapping
    public CameraFovConfig upsert(@Valid @RequestBody CameraFovConfig config) {
        return registry.upsertCamera(config);
    }

    @DeleteMapping("/{name}")
    public void remove(@PathVariable String name) {
        registry.removeCamera(name);
    }

    @GetMapping
    public List<CameraFovConfig> list() {
        return registry.listCameras();
    }
}
