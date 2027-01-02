/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : TextChecker.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

import tn.supcom.cot.api.controllers.alerting.AlertLevel;
import tn.supcom.cot.api.entities.BarrierState;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Contrôle d'un texte rédigé par l'IA avant de le montrer : chaque nombre doit exister dans les valeurs de la
 * station AVEC LA MÊME UNITÉ, et la couleur, la tendance et l'état de la barrière ne doivent pas les contredire.
 * Au moindre doute le texte est refusé et l'explication automatique le remplace : mieux vaut un refus de trop.
 * <p>Ce contrôle ne comprend pas le sens des phrases : le texte reste signalé « à vérifier » dans la page.</p>
 */
final class TextChecker {
    static final int MAX_LENGTH = 1200;

    private enum Unit { PERCENT, SPEED, CM, MINUTE, SECOND }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final String CM = "(?:cm|centimètres?)";
    /** Groupes 2 à 6 : une unité chacun, dans l'ordre de {@link Unit}. */
    private static final Pattern NUMBER = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(?:(%|pour\\s*cent\\b)|(" + CM
            + "\\s*(?:/|par)\\s*min(?:ute)?\\b)|(" + CM + "\\b)|(min(?:utes?)?\\b)|(s(?:ec(?:ondes?)?)?\\b))?", FLAGS);
    /** « 12/60 s » (temporisation de réouverture) : l'unité vaut pour les deux nombres. */
    private static final Pattern PROGRESS = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)\\s*s\\b", FLAGS);
    /** Quantités que le contrôle des chiffres ne verrait pas. */
    private static final Pattern IN_WORDS = Pattern.compile("\\b(?:une?|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|quinze|vingt"
            + "|trente|quarante|cinquante|soixante|cent|mille|dizaines?|quelques)\\s+(?:de\\s+)?(?:minutes?|secondes?|centim|cm|pour\\s*cent|%)"
            + "|\\b(?:heures?|moitié|demi|quart|tiers|double|triple)\\b", FLAGS);
    private static final Pattern COLOR = Pattern.compile("\\b(vert|jaune|orange|rouge)(?:e|s|es)?\\b", FLAGS);
    private static final Pattern RISING = Pattern.compile("\\b(?:monte(?:nt)?|augmente(?:nt)?|grimpe(?:nt)?|en hausse)\\b", FLAGS);
    private static final Pattern FALLING = Pattern.compile("\\b(?:baisse(?:nt)?|descend(?:ent)?|diminue(?:nt)?|recule(?:nt)?|en baisse)\\b", FLAGS);
    private static final Pattern STABLE = Pattern.compile("\\b(?:stables?|stagne(?:nt)?)\\b", FLAGS);
    private static final Pattern BARRIER_OPEN = Pattern.compile("\\bbarrière\\b[^.;:!?]{0,40}\\b(?:ouverte|levée)\\b", FLAGS);
    private static final Pattern BARRIER_CLOSED = Pattern.compile("\\bbarrière\\b[^.;:!?]{0,40}\\b(?:fermée|baissée|abaissée)\\b", FLAGS);

    private TextChecker() {
    }

    /** @return la raison du refus, ou vide si le texte respecte les valeurs */
    static Optional<String> problem(String text, SituationFacts f) {
        if (text == null || text.isBlank()) return Optional.of("empty");
        if (text.length() > MAX_LENGTH) return Optional.of("too long");
        var allowed = allowedNumbers(f);
        var m = NUMBER.matcher(spread(text));
        while (m.find()) {
            var unit = unit(m);
            if (unit == null || !allowed.get(unit).contains(value(m.group(1)))) return Optional.of("number: " + m.group().strip());
        }
        var words = IN_WORDS.matcher(text);
        if (words.find()) return Optional.of("quantity in words: " + words.group());

        Set<String> colors = new HashSet<>();
        colors.add(SituationFacts.color(f.alertLevel()));
        if (f.alertReasons() != null) COLOR.matcher(f.alertReasons()).results().forEach(r -> colors.add(r.group(1).toLowerCase()));
        var c = COLOR.matcher(text);
        while (c.find()) if (!colors.contains(c.group(1).toLowerCase())) return Optional.of("level: " + c.group());

        int trend = f.trend();
        if (trend <= 0 && RISING.matcher(text).find()) return Optional.of("trend: rising");
        if (trend >= 0 && FALLING.matcher(text).find()) return Optional.of("trend: falling");
        if ((trend != 0 || f.slopeCmPerMin() == null) && STABLE.matcher(text).find()) return Optional.of("trend: stable");
        if (f.barrier() != BarrierState.OPEN && BARRIER_OPEN.matcher(text).find()) return Optional.of("barrier: open");
        if (f.barrier() != BarrierState.CLOSED && BARRIER_CLOSED.matcher(text).find()) return Optional.of("barrier: closed");

        String lower = text.toLowerCase();
        if (f.offline() != null && !lower.contains("répond")) return Optional.of("silent station not mentioned");
        if (f.sensorFault() != null && !lower.contains("capteur")) return Optional.of("faulty sensor not mentioned");
        if (f.alertLevel().isAtLeast(AlertLevel.ORANGE) && !lower.contains(SituationFacts.color(f.alertLevel()))) {
            return Optional.of("level not mentioned");
        }
        return Optional.empty();
    }

    private static Map<Unit, Set<BigDecimal>> allowedNumbers(SituationFacts f) {
        Map<Unit, Set<BigDecimal>> allowed = new EnumMap<>(Unit.class);
        for (var u : Unit.values()) allowed.put(u, new HashSet<>());
        add(allowed.get(Unit.CM), f.levelCm());
        add(allowed.get(Unit.PERCENT), f.levelPct());
        add(allowed.get(Unit.PERCENT), f.rain() == null ? null : f.rain() * 100);
        add(allowed.get(Unit.SPEED), f.slopeCmPerMin() == null ? null : Math.abs(f.slopeCmPerMin()));
        add(allowed.get(Unit.MINUTE), f.minutesToOverflow());
        add(allowed.get(Unit.MINUTE), f.minutesSinceMeasurement() == null ? null : f.minutesSinceMeasurement().doubleValue());
        if (f.alertReasons() != null) {
            var m = NUMBER.matcher(spread(f.alertReasons()));
            while (m.find()) if (unit(m) != null) add(allowed.get(unit(m)), value(m.group(1)).doubleValue());
        }
        return allowed;
    }

    /** Une valeur peut être citée telle quelle ou arrondie. */
    private static void add(Set<BigDecimal> set, Double v) {
        if (v == null) return;
        set.add(BigDecimal.valueOf(v).stripTrailingZeros());
        set.add(SituationFacts.round(v, 1).stripTrailingZeros());
        set.add(SituationFacts.round(v, 0).stripTrailingZeros());
    }

    private static String spread(String text) {
        return PROGRESS.matcher(text).replaceAll("$1 s / $2 s");
    }

    private static BigDecimal value(String digits) {
        return new BigDecimal(digits.replace(',', '.')).stripTrailingZeros();
    }

    private static Unit unit(java.util.regex.Matcher m) {
        for (var u : Unit.values()) if (m.group(u.ordinal() + 2) != null) return u;
        return null;
    }
}
