/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : RateLimiterTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

/** Limite par clé sur une fenêtre glissante. */
class RateLimiterTest {
    /** Horloge avancée à la main. */
    private static final class ManualClock extends Clock {
        private Instant now = Instant.parse("2027-01-02T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private final ManualClock clock = new ManualClock();

    @Test
    void blocksAfterTheLimitAndKeepsKeysSeparate() {
        var limiter = new RateLimiter(2, Duration.ofHours(1), clock);
        assertTrue(limiter.tryAcquire("10.0.0.1"));
        assertTrue(limiter.tryAcquire("10.0.0.1"));
        assertFalse(limiter.tryAcquire("10.0.0.1"));
        assertTrue(limiter.tryAcquire("10.0.0.2"), "une autre adresse n'est pas bloquée");
    }

    @Test
    void windowSlidesAndRefusalsAreNotCounted() {
        var limiter = new RateLimiter(2, Duration.ofHours(1), clock);
        assertTrue(limiter.tryAcquire("ip"));
        clock.advance(Duration.ofMinutes(40));
        assertTrue(limiter.tryAcquire("ip"));
        assertFalse(limiter.tryAcquire("ip"));
        clock.advance(Duration.ofMinutes(20));   // la première action sort de la fenêtre, pas la deuxième
        assertTrue(limiter.tryAcquire("ip"));
        assertFalse(limiter.tryAcquire("ip"));
    }

    @Test
    void zeroClosesAccess() {
        assertFalse(new RateLimiter(0, Duration.ofHours(1), clock).tryAcquire("ip"));
    }
}
