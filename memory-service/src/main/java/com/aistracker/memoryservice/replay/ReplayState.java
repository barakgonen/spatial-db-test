package com.aistracker.memoryservice.replay;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Tracks whether the in-memory cache has finished replaying
 * {@code track-observations} from the beginning after a (re)start. REST
 * endpoints are gated on {@link #isReady()}; the elapsed time between
 * {@link #markReplaying()} and {@link #markReady()} is the "cache rebuild
 * duration" metric called for by the spec's recovery tests.
 */
@Component
public class ReplayState {

    private volatile boolean ready = false;
    private volatile Instant replayStartedAt;
    private volatile Instant replayCompletedAt;

    public synchronized void markReplaying() {
        ready = false;
        replayStartedAt = Instant.now();
        replayCompletedAt = null;
    }

    public synchronized void markReady() {
        if (!ready) {
            ready = true;
            replayCompletedAt = Instant.now();
        }
    }

    public boolean isReady() {
        return ready;
    }

    public Duration rebuildDuration() {
        if (replayStartedAt == null) {
            return Duration.ZERO;
        }
        Instant end = replayCompletedAt != null ? replayCompletedAt : Instant.now();
        return Duration.between(replayStartedAt, end);
    }
}
