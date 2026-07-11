package com.aistracker.common.sector;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

/** Identical REST control surface for the recurring sector query on both architectures. */
@RequestMapping("/sector-subscription")
public abstract class AbstractSectorSubscriptionController {

    protected abstract SectorSubscriptionManager manager();

    @PostMapping
    public SectorConfig start(@Valid @RequestBody SectorConfig config) {
        return manager().start(config);
    }

    @DeleteMapping
    public void stop() {
        manager().stop();
    }

    @GetMapping
    public SectorConfig status() {
        return manager().currentConfig();
    }
}
