/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : RateLimiter.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Limite le nombre d'actions par clé (adresse IP, compte...) sur une fenêtre de temps glissante.
 * <p>Compteurs en mémoire : ils repartent de zéro au redémarrage, ce qui suffit pour un serveur unique.
 * Les clés sans action récente sont oubliées, la mémoire ne grossit donc pas indéfiniment.</p>
 */
public final class RateLimiter {
    private final int max;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> history = new HashMap<>();

    /**
     * @param max    nombre d'actions autorisées par clé et par fenêtre (0 : toujours refusé)
     * @param window durée de la fenêtre
     * @param clock  horloge (remplacée dans les tests)
     */
    public RateLimiter(int max, Duration window, Clock clock) {
        this.max = max;
        this.window = window;
        this.clock = clock;
    }

    /** Compte une action pour cette clé. @return faux si la limite est déjà atteinte (rien n'est compté) */
    public synchronized boolean tryAcquire(String key) {
        Instant now = clock.instant();
        Instant oldest = now.minus(window);
        history.values().removeIf(times -> {
            while (!times.isEmpty() && !times.peekFirst().isAfter(oldest)) times.removeFirst();
            return times.isEmpty();
        });
        var times = history.get(key);
        if ((times == null ? 0 : times.size()) >= max) return false;
        history.computeIfAbsent(key, k -> new ArrayDeque<>()).addLast(now);
        return true;
    }
}
