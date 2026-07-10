package com.aistracker.memoryservice.health;

import com.aistracker.memoryservice.replay.ReplayState;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("replayReadiness")
public class ReplayReadinessIndicator implements HealthIndicator {

    private final ReplayState replayState;

    public ReplayReadinessIndicator(ReplayState replayState) {
        this.replayState = replayState;
    }

    @Override
    public Health health() {
        Health.Builder builder = replayState.isReady() ? Health.up() : Health.down();
        return builder.withDetail("rebuildDurationMs", replayState.rebuildDuration().toMillis()).build();
    }
}
