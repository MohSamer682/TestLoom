package io.testloom.common;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** The database keeps microseconds, so a time returned straight after an insert must not carry more. */
public final class DbTime {

    private DbTime() {
    }

    public static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
