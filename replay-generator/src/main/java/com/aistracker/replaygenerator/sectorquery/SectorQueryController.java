package com.aistracker.replaygenerator.sectorquery;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sector-query")
public class SectorQueryController {

    private final SectorQueryRunner runner;

    public SectorQueryController(SectorQueryRunner runner) {
        this.runner = runner;
    }

    @PostMapping("/start")
    public SectorQueryStatus start(@Valid @RequestBody SectorQueryConfig config) {
        return runner.start(config);
    }

    @PostMapping("/stop")
    public SectorQueryStatus stop() {
        return runner.stop();
    }

    @GetMapping("/status")
    public SectorQueryStatus status() {
        return runner.status();
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<String> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
    }
}
