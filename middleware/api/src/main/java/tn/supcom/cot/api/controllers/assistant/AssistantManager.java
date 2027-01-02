/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : AssistantManager.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.cot.api.controllers.assistant.LlmClient.LlmException;
import tn.supcom.cot.api.controllers.managers.AppConfig;
import tn.supcom.cot.api.controllers.managers.RateLimiter;
import tn.supcom.cot.api.controllers.managers.StationManager;
import tn.supcom.cot.api.controllers.repositories.AssistantLogRepository;
import tn.supcom.cot.api.dto.ExplanationDto;
import tn.supcom.cot.api.entities.AssistantLog;
import tn.supcom.cot.api.entities.Station;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.logging.Logger;

/**
 * « Expliquer la situation » : décrit en français l'état d'une station. L'IA ne fait que rédiger : elle n'envoie
 * aucune commande et ne change aucune alerte. Sans clé, en cas d'échec, de texte refusé par {@link TextChecker} ou
 * de limite atteinte, l'opérateur reçoit l'explication automatique.
 * <p>Sans transaction, volontairement : aucune connexion à la base n'est retenue pendant l'appel.</p>
 */
@ApplicationScoped
public class AssistantManager {
    public static final String LLM = "llm";
    public static final String FALLBACK = "fallback";
    private static final Logger LOG = Logger.getLogger(AssistantManager.class.getName());

    static final String INSTRUCTIONS = """
            Tu décris l'état d'une station de surveillance des inondations à un opérateur, en français simple.
            Le message contient les seules données connues, en JSON. Écris 2 à 5 phrases courtes, au présent, en texte brut \
            (ni titre, ni liste, ni Markdown).
            Règles :
            - commence par le niveau d'alerte (sa couleur) et ce qui l'explique ;
            - n'utilise que les nombres présents dans les données, en chiffres, chacun suivi de la même unité (cm, %, cm par minute, min) ;
            - ne convertis, ne calcules et ne compares rien ; ne cite aucun autre seuil ;
            - « pluie_pourcent » est une intensité mesurée, pas une probabilité ;
            - si la station ne répond plus ou si le capteur est défaillant, dis-le d'abord et précise que la situation actuelle est inconnue ;
            - n'invente ni cause, ni lieu, ni conséquence, ni prévision ; ne parle pas d'une donnée absente ;
            - ne donne aucun ordre ni conseil, et n'annonce aucune action.""";

    private final StationManager stations;
    private final LlmClient llm;
    private final AssistantLogRepository logs;
    private final RateLimiter limiter;
    private final Clock clock;

    /** Requis par CDI (proxy). */
    protected AssistantManager() {
        this(null, null, null, null, null);
    }

    @Inject
    public AssistantManager(StationManager stations, LlmClient llm, AssistantLogRepository logs) {
        this(stations, llm, logs, new RateLimiter(AppConfig.getInt("assistant.max.per.hour", 30), Duration.ofHours(1),
                Clock.systemUTC()), Clock.systemUTC());
    }

    AssistantManager(StationManager stations, LlmClient llm, AssistantLogRepository logs, RateLimiter limiter, Clock clock) {
        this.stations = stations;
        this.llm = llm;
        this.logs = logs;
        this.limiter = limiter;
        this.clock = clock;
    }

    /**
     * Explique la situation d'une station.
     *
     * @throws jakarta.persistence.EntityNotFoundException si la station n'existe pas
     */
    public ExplanationDto explain(String stationCode, String username) {
        if (stationCode == null || stationCode.isBlank()) throw new IllegalArgumentException("station required");
        return explain(stations.find(stationCode), username);
    }

    ExplanationDto explain(Station station, String username) {
        Instant start = clock.instant();
        var facts = SituationFacts.of(station, start);
        String data = facts.forModel().toString();
        String text = null;
        String reason = null;
        boolean called = false;
        if (!llm.configured()) {
            reason = "no key";
        } else if (!limiter.tryAcquire(username)) {
            reason = "user limit";
        } else {
            called = true;
            try {
                String written = llm.write(INSTRUCTIONS, data).strip().replaceAll("\\s+", " ");
                reason = TextChecker.problem(written, facts).map(p -> "rejected, " + p).orElse(null);
                if (reason == null) text = written;
            } catch (LlmException e) {
                reason = e.getMessage();
            }
            if (reason != null) LOG.warning("Assistant: automatic text used (" + reason + ")");
        }
        String source = text == null ? FALLBACK : LLM;
        if (text == null) text = FallbackText.of(facts);
        Instant end = clock.instant();
        logs.persist(new AssistantLog(end, station.getCode(), username, source, called ? llm.model() : null, reason, data, text,
                Duration.between(start, end).toMillis()));
        return new ExplanationDto(text, source, facts, end);
    }
}
