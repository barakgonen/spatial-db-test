package com.aistracker.replaygenerator.web;

import com.aistracker.replaygenerator.simulation.BenchmarkConfig;
import com.aistracker.replaygenerator.simulation.BenchmarkRunner;
import com.aistracker.replaygenerator.simulation.BenchmarkStatus;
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
@RequestMapping("/benchmarks")
public class BenchmarkControlController {

    private final BenchmarkRunner runner;

    public BenchmarkControlController(BenchmarkRunner runner) {
        this.runner = runner;
    }

    @PostMapping("/start")
    public BenchmarkStatus start(@Valid @RequestBody BenchmarkConfig config) {
        return runner.start(config);
    }

    @PostMapping("/stop")
    public BenchmarkStatus stop() {
        return runner.stop();
    }

    @GetMapping("/status")
    public BenchmarkStatus status() {
        return runner.status();
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<String> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(ex.getMessage());
    }
}
