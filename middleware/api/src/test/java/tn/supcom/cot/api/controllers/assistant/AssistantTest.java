/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : AssistantTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tn.supcom.cot.api.controllers.alerting.AlertLevel;
import tn.supcom.cot.api.controllers.managers.RateLimiter;
import tn.supcom.cot.api.controllers.repositories.AssistantLogRepository;
import tn.supcom.cot.api.entities.AssistantLog;
import tn.supcom.cot.api.entities.BarrierState;
import tn.supcom.cot.api.entities.Station;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Assistant : texte automatique exact, texte de l'IA contrôlé, réponse dans tous les cas. */
class AssistantTest {
    private static final Clock CLOCK = Clock.fixed(Situations.NOW, ZoneOffset.UTC);
    private final List<AssistantLog> logs = new ArrayList<>();
    private final List<String> sent = new ArrayList<>();

    /** Réponse simulée de l'IA ; une exception si elle commence par « ! ». */
    private AssistantManager manager(String answer, int limit) {
        return new AssistantManager(null, new LlmClient() {
            @Override
            public boolean configured() {
                return answer != null;
            }

            @Override
            public String model() {
                return "essai";
            }

            @Override
            public String write(String instructions, String data) throws LlmException {
                sent.add(data);
                if (answer.startsWith("!")) throw new LlmException(answer.substring(1));
                return answer;
            }
        }, new AssistantLogRepository() {
            @Override
            public AssistantLog persist(AssistantLog log) {
                logs.add(log);
                return log;
            }
        }, new RateLimiter(limit, Duration.ofHours(1), CLOCK), CLOCK);
    }

    private static List<Station> situations() {
        return Situations.all();
    }

    private static SituationFacts facts(Station s) {
        return SituationFacts.of(s, Situations.NOW);
    }

    private static Station red() {
        return Situations.station(AlertLevel.RED, 6.5, 32.5, 5.3, 1.0, 2.6, BarrierState.CLOSED,
                "niveau 33 % du seuil critique ; montée rapide (5.3 cm/min) ; débordement prévu dans 2.6 min");
    }

    @Test
    void twentySituationsAreCovered() {
        assertEquals(20, situations().size());
    }

    @ParameterizedTest
    @MethodSource("situations")
    void everyNumberOfTheAutomaticTextExistsInTheFacts(Station s) {
        var f = facts(s);
        String text = FallbackText.of(f);
        assertEquals(Optional.empty(), TextChecker.problem(text, f), text);
        assertFalse(text.contains("null"), text);
    }

    @ParameterizedTest
    @MethodSource("situations")
    void anyChangedNumberIsDetected(Station s) {
        var f = facts(s);
        String text = FallbackText.of(f);
        var m = Pattern.compile("\\d+(,\\d+)?").matcher(text);
        while (m.find()) {
            String wrong = text.substring(0, m.start()) + "777" + text.substring(m.end());
            assertTrue(TextChecker.problem(wrong, f).isPresent(), wrong);
        }
    }

    @ParameterizedTest
    @MethodSource("situations")
    void modelReceivesNoNameAccountOrPosition(Station s) {
        s.setLatitude(36.8625);
        manager("x", 9).explain(s, "amine");
        assertFalse(sent.get(0).matches("(?s).*(Ariana|amine|upstream|nouvelle|36[.,]8).*"), sent.get(0));
    }

    @Test
    void automaticTextReadsWell() {
        assertEquals("La station est au niveau rouge (danger). L’eau atteint 6,5 cm, soit 33 % du niveau critique. "
                + "Le niveau monte de 5,3 cm par minute. Il pleut (intensité 100 %). À ce rythme, le débordement est estimé "
                + "dans 3 min. La barrière est fermée.", FallbackText.of(facts(red())));
    }

    @Test
    void staleForecastsAreNeverRepeated() {
        var s = red();
        s.setOnline(false);
        s.setLastMeasurementAt(Situations.NOW.minusSeconds(3600));
        var f = facts(s);
        assertNull(f.minutesToOverflow());
        assertNull(f.slopeCmPerMin());
        assertNull(f.alertReasons());
        assertEquals("La station ne répond plus : la situation actuelle n’est pas connue. Dernier niveau d’alerte connu : rouge. "
                + "Dernière mesure : 6,5 cm, soit 33 % du niveau critique, il y a 60 min. La barrière est fermée.", FallbackText.of(f));
    }

    @Test
    void faithfulAnswerOfTheModelIsUsed() {
        var answer = manager("Niveau rouge : l’eau atteint 6,5 cm (33\u202f% du niveau critique)\n et monte vite, à 5,3 centimètres par minute. "
                + "Un débordement est estimé dans 3 minutes. La barrière est fermée.", 9).explain(red(), "operator");
        assertEquals("llm", answer.source());
        assertFalse(answer.text().contains("\n"));
        assertEquals("essai", logs.get(0).getModel());
        assertNull(logs.get(0).getReason());
        assertEquals("operator", logs.get(0).getRequestedBy());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Niveau rouge : débordement dans 12 min.",                       // nombre inventé
            "Niveau rouge : l’eau atteint 33 cm.",                           // bon nombre, mauvaise unité
            "Niveau rouge : l’eau monte de 5,3 cm.",                         // vitesse présentée comme un niveau
            "Niveau rouge, seuil de 85 % bientôt dépassé.",                  // seuil ajouté
            "Niveau rouge. Appelez le 198.",                                 // numéro ajouté
            "Niveau rouge : débordement dans deux minutes.",                 // nombre en lettres
            "Niveau rouge : débordement dans une demi-heure.",
            "Niveau vert, tout va bien.",                                    // mauvaise couleur
            "Niveau rouge : l’eau baisse.",                                  // tendance contraire
            "Niveau rouge, situation stable.",
            "Niveau rouge. La barrière est actuellement ouverte.",           // état contraire
            "L’eau atteint 6,5 cm.",                                         // niveau grave passé sous silence
            "   "})
    void unfaithfulAnswerIsReplaced(String written) {
        var answer = manager(written, 9).explain(red(), "operator");
        assertEquals("fallback", answer.source(), written);
        assertEquals(FallbackText.of(facts(red())), answer.text());
        assertTrue(logs.get(0).getReason().startsWith("rejected, "), logs.get(0).getReason());
    }

    /** Chaque verbe n'est accepté que si le niveau évolue dans ce sens (1 monte, -1 baisse, 0 stable). */
    @ParameterizedTest
    @CsvSource({"1,monte", "1,montent", "1,augmente", "1,est en hausse", "-1,baisse", "-1,baissent", "-1,descend", "-1,diminue",
            "-1,recule", "-1,est en baisse", "0,est stable", "0,stagne"})
    void trendMustMatchTheMeasures(int direction, String verb) {
        for (int actual = -1; actual <= 1; actual++) {
            var s = red();
            s.setSlopeCmPerMin(actual * 2.0);
            assertEquals(actual == direction, TextChecker.problem("Niveau rouge : l’eau " + verb + ".", facts(s)).isEmpty(),
                    verb + " alors que la tendance vaut " + actual);
        }
    }

    @Test
    void unknownSituationMustBeSaid() {
        var silent = Situations.all().get(16);
        assertEquals("fallback", manager("Niveau rouge, la barrière est fermée.", 9).explain(silent, "o").source());
        assertEquals("llm", manager("La station ne répond plus depuis 12 min ; son dernier niveau connu est rouge.", 9).explain(silent, "o").source());
    }

    @Test
    void operatorAlwaysGetsAnAnswer() {
        assertEquals("fallback", manager(null, 9).explain(red(), "operator").source());
        assertEquals("fallback", manager("!http 429", 9).explain(red(), "operator").source());
        assertEquals(List.of("no key", "http 429"), logs.stream().map(AssistantLog::getReason).toList());
        assertNull(logs.get(0).getModel(), "aucun appel sans clé");
        assertEquals(1, sent.size());
    }

    @Test
    void callsAreLimitedPerUser() {
        var m = manager("Niveau rouge.", 2);
        var sources = new ArrayList<String>();
        for (var who : List.of("a", "a", "a", "b")) sources.add(m.explain(red(), who).source());
        assertEquals(List.of("llm", "llm", "fallback", "llm"), sources);
        assertEquals("user limit", logs.get(2).getReason());
        assertEquals(3, sent.size());
    }

    @Test
    void stationIsRequired() {
        assertThrows(IllegalArgumentException.class, () -> manager(null, 9).explain((String) null, "operator"));
        assertThrows(IllegalArgumentException.class, () -> manager(null, 9).explain(" ", "operator"));
    }
}
