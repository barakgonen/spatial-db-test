package com.aistracker.interfaceservice.validation;

import com.aistracker.common.model.TrackObservation;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Business-rule checks beyond bean validation (which already covers
 * required fields and lat/lon range): rejects observations timestamped
 * implausibly far in the future, a case bean validation can't express.
 */
@Component
public class ObservationValidator {

    private static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);

    public void validate(TrackObservation observation) {
        if (observation.getTimestamp().isAfter(Instant.now().plus(MAX_CLOCK_SKEW))) {
            throw new ObservationValidationException(
                    "timestamp is too far in the future: " + observation.getTimestamp());
        }
    }
}
