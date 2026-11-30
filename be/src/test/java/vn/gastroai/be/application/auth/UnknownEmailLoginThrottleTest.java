package vn.gastroai.be.application.auth;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnknownEmailLoginThrottleTest {

    private static final Instant NOW = Instant.parse("2026-12-01T03:00:00Z");
    private final UnknownEmailLoginThrottle throttle =
            new UnknownEmailLoginThrottle(new LoginSecurityPolicy(5, 10, 90));

    @Test
    void locksOnFifthFailureForTenMinutes() {
        for (int i = 0; i < 4; i++) {
            throttle.registerFailure("ai@do.vn", NOW);
        }
        assertFalse(throttle.lockedUntil("ai@do.vn", NOW).isPresent());

        throttle.registerFailure("ai@do.vn", NOW);

        assertEquals(NOW.plus(Duration.ofMinutes(10)), throttle.lockedUntil("ai@do.vn", NOW).orElseThrow());
        assertFalse(throttle.lockedUntil("ai@do.vn", NOW.plus(Duration.ofMinutes(11))).isPresent());
    }

    @Test
    void emailIsMatchedIgnoringCaseAndSpaces() {
        for (int i = 0; i < 5; i++) {
            throttle.registerFailure(" Ai@Do.VN ", NOW);
        }

        assertTrue(throttle.lockedUntil("ai@do.vn", NOW).isPresent());
    }

    @Test
    void forgetsEmailsNotTriedForADay() {
        throttle.registerFailure("cu@do.vn", NOW);

        throttle.registerFailure("moi@do.vn", NOW.plus(Duration.ofHours(25)));

        assertEquals(1, throttle.trackedCount());
    }
}
