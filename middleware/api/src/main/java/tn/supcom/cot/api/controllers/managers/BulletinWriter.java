/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : BulletinWriter.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import tn.supcom.cot.api.controllers.alerting.AlertLevel;
import tn.supcom.cot.api.entities.BarrierState;
import tn.supcom.cot.api.entities.Station;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Rédige le brouillon d'un bulletin à partir de l'état des stations, avec des phrases fixes (pas d'IA).
 * Une station muette ou au capteur défaillant est signalée : elle ne compte jamais comme « normale ».
 */
final class BulletinWriter {
    /** Au-delà, les stations les moins graves sont seulement comptées (texte de 2000 caractères au plus). */
    static final int MAX_STATIONS = 10;
    private static final int MAX_NAME = 80;

    record Texts(String fr, String ar) {
    }

    /** Ce qu'on dit d'une station, du plus grave au moins grave. */
    private enum Situation {
        CLOSED("route fermée. N’empruntez pas cet axe.", "الطريق مغلقة. لا تسلكوا هذا الطريق."),
        DANGER("danger d’inondation. N’empruntez pas cet axe.", "خطر فيضان. لا تسلكوا هذا الطريق."),
        RISING("montée des eaux. Redoublez de prudence.", "ارتفاع منسوب المياه. توخّوا الحذر الشديد."),
        UNKNOWN("mesure indisponible. Restez prudents.", "القياس غير متوفر. توخّوا الحذر."),
        WATCH("vigilance renforcée.", "يقظة معزّزة."),
        NORMAL("", "");

        private final String fr;
        private final String ar;

        Situation(String fr, String ar) {
            this.fr = fr;
            this.ar = ar;
        }

        static Situation of(Station s) {
            if (s.getBarrier() == BarrierState.CLOSED) return CLOSED;
            if (s.getAlertLevel() == AlertLevel.RED) return DANGER;
            if (!s.isOnline() || s.isSensorFault()) return UNKNOWN;
            return switch (s.getAlertLevel()) {
                case ORANGE -> RISING;
                case YELLOW -> WATCH;
                default -> NORMAL;
            };
        }
    }

    private record Line(String name, Situation situation) {
    }

    private BulletinWriter() {
    }

    static Texts draft(List<Station> stations) {
        var lines = stations.stream().map(s -> new Line(shortName(s.getName()), Situation.of(s)))
                .filter(l -> l.situation() != Situation.NORMAL)
                .sorted(Comparator.comparing(Line::situation)).toList();
        List<String> fr = new ArrayList<>();
        List<String> ar = new ArrayList<>();
        if (stations.isEmpty()) {
            fr.add("Aucune mesure n’est disponible pour le moment.");
            ar.add("لا توجد قياسات متوفرة حاليًا.");
        } else if (lines.isEmpty()) {
            fr.add("Situation normale sur tous les points surveillés du Grand Tunis.");
            ar.add("الوضع عادي في جميع النقاط المراقبة بتونس الكبرى.");
        } else {
            fr.add("Situation dans le Grand Tunis :");
            ar.add("الوضع في تونس الكبرى:");
            for (var l : lines.subList(0, Math.min(MAX_STATIONS, lines.size()))) {
                fr.add("• " + l.name() + " : " + l.situation().fr);
                // U+2068 et U+2069 isolent le nom écrit en français du sens de lecture arabe
                ar.add("• \u2068" + l.name() + "\u2069: " + l.situation().ar);
            }
            if (lines.size() > MAX_STATIONS) {
                fr.add("• Autres points signalés : " + (lines.size() - MAX_STATIONS) + ".");
                ar.add("• نقاط أخرى تستوجب الانتباه: " + (lines.size() - MAX_STATIONS) + ".");
            }
            if (lines.size() < stations.size()) {
                fr.add("• Autres points surveillés : situation normale.");
                ar.add("• بقية النقاط المراقبة: الوضع عادي.");
            }
        }
        fr.add("Ne franchissez jamais une barrière fermée. Protection civile : 198.");
        ar.add("لا تتجاوزوا أبدًا حاجزًا مغلقًا. الحماية المدنية: 198.");
        return new Texts(String.join("\n", fr), String.join("\n", ar));
    }

    private static String shortName(String name) {
        String n = name.strip().replaceAll("\\s+", " ");
        return n.length() <= MAX_NAME ? n : n.substring(0, MAX_NAME - 1) + "…";
    }
}
