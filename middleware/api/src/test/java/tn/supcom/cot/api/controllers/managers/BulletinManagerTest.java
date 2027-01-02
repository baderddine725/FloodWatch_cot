/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end (tests)
 *  Fichier   : BulletinManagerTest.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.managers;

import org.junit.jupiter.api.Test;
import tn.supcom.cot.api.controllers.alerting.AlertLevel;
import tn.supcom.cot.api.controllers.repositories.BulletinRepository;
import tn.supcom.cot.api.controllers.repositories.StationRepository;
import tn.supcom.cot.api.dto.BulletinDto;
import tn.supcom.cot.api.dto.Requests;
import tn.supcom.cot.api.entities.BarrierState;
import tn.supcom.cot.api.entities.Bulletin;
import tn.supcom.cot.api.entities.BulletinStatus;
import tn.supcom.cot.api.entities.Station;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Bulletins : rédaction du brouillon, correction, publication définitive par une personne. */
class BulletinManagerTest {
    private final List<Station> stations = new ArrayList<>();
    private final Map<UUID, Bulletin> rows = new HashMap<>();

    private final BulletinManager manager = new BulletinManager(new BulletinRepository() {
        @Override
        public Bulletin persist(Bulletin b) {
            rows.put(b.getId(), b);
            return b;
        }

        @Override
        public Bulletin lock(UUID id) {
            return rows.get(id);
        }
    }, new StationRepository() {
        @Override
        public List<Station> listOrdered() {
            return stations;
        }
    });

    private Station station(String name, AlertLevel level, BarrierState barrier) {
        var s = new Station();
        s.setName(name);
        s.setAlertLevel(level);
        s.setBarrier(barrier);
        s.setOnline(true);
        stations.add(s);
        return s;
    }

    private static Requests.BulletinTexts texts(String fr, String ar) {
        return new Requests.BulletinTexts(fr, ar);
    }

    @Test
    void draftIsNotPublicAndTellsTheWorstFirst() {
        station("Tranquille", AlertLevel.GREEN, BarrierState.OPEN);
        station("Jaune", AlertLevel.YELLOW, BarrierState.OPEN);
        station("Barrée", AlertLevel.RED, BarrierState.CLOSED);
        station("Orange", AlertLevel.ORANGE, BarrierState.OPEN);
        station("Rouge ouverte", AlertLevel.RED, BarrierState.OPEN);
        var b = manager.prepare("operator");
        assertEquals(BulletinStatus.DRAFT, b.getStatus());
        assertNull(b.getPublishedAt());
        assertEquals("operator", b.getAuthor());
        assertEquals(List.of("Situation dans le Grand Tunis :",
                "• Barrée : route fermée. N’empruntez pas cet axe.",
                "• Rouge ouverte : danger d’inondation. N’empruntez pas cet axe.",
                "• Orange : montée des eaux. Redoublez de prudence.",
                "• Jaune : vigilance renforcée.",
                "• Autres points surveillés : situation normale.",
                "Ne franchissez jamais une barrière fermée. Protection civile : 198."), b.getTextFr().lines().toList());
        assertEquals(7, b.getTextAr().lines().count(), "mêmes lignes en arabe");
        assertTrue(b.getTextAr().contains("\u2068Barrée\u2069: الطريق مغلقة"));
    }

    @Test
    void silentOrFaultyStationIsNeverCalledNormal() {
        station("Muette", AlertLevel.GREEN, BarrierState.OPEN).setOnline(false);
        station("En panne", AlertLevel.YELLOW, BarrierState.OPEN).setSensorFault(true);
        station("Muette et fermée", AlertLevel.ORANGE, BarrierState.CLOSED).setOnline(false);
        var fr = manager.prepare("operator").getTextFr();
        assertFalse(fr.contains("normale"), fr);
        assertTrue(fr.contains("Muette : mesure indisponible"));
        assertTrue(fr.contains("En panne : mesure indisponible"));
        assertTrue(fr.contains("Muette et fermée : route fermée"), "la fermeture reste l'information utile");
    }

    @Test
    void quietAndEmptySituations() {
        assertTrue(manager.prepare("o").getTextFr().startsWith("Aucune mesure"), "aucune station");
        station("Tranquille", AlertLevel.GREEN, BarrierState.OPEN);
        assertTrue(manager.prepare("o").getTextFr().startsWith("Situation normale sur tous les points"));
    }

    @Test
    void longDraftStaysWithinTheLimit() {
        for (int i = 0; i < 40; i++) station(i + " " + "nom très long ".repeat(18), AlertLevel.RED, BarrierState.OPEN);
        var b = manager.prepare("operator");
        assertTrue(b.getTextFr().length() <= Bulletin.MAX_LENGTH && b.getTextAr().length() <= Bulletin.MAX_LENGTH);
        assertTrue(b.getTextFr().contains("Autres points signalés : 30."));
    }

    @Test
    void publishedBulletinNeverChanges() {
        var id = manager.prepare("operator").getId();
        manager.edit(id, texts("  Texte relu  ", null));
        manager.edit(id, texts(null, "نص"));
        var b = manager.publish(id, "admin");
        assertEquals("Texte relu", b.getTextFr());
        assertEquals("نص", b.getTextAr());
        assertEquals(BulletinStatus.PUBLISHED, b.getStatus());
        assertEquals("admin", b.getPublishedBy());
        var at = b.getPublishedAt();
        assertThrows(Bulletin.AlreadyPublishedException.class, () -> manager.edit(id, texts("Autre", "آخر")));
        assertThrows(Bulletin.AlreadyPublishedException.class, () -> manager.publish(id, "operator"));
        assertEquals("Texte relu", b.getTextFr());
        assertSame(at, b.getPublishedAt());
    }

    @Test
    void bothLanguagesAreRequiredToPublish() {
        var id = manager.prepare("operator").getId();
        for (var t : List.of(texts("", "نص"), texts("Texte", " \n "))) {
            manager.edit(id, t);
            assertThrows(IllegalArgumentException.class, () -> manager.publish(id, "operator"));
            assertEquals(BulletinStatus.DRAFT, rows.get(id).getStatus());
        }
    }

    @Test
    void invalidTextsAreRejected() {
        var id = manager.prepare("operator").getId();
        var before = rows.get(id).getTextFr();
        assertThrows(IllegalArgumentException.class, () -> manager.edit(id, null));
        assertThrows(IllegalArgumentException.class, () -> manager.edit(id, texts(null, null)));
        assertThrows(IllegalArgumentException.class, () -> manager.edit(id, texts("x".repeat(2001), null)));
        assertThrows(IllegalArgumentException.class, () -> manager.edit(id, texts("a\0b", null)));
        assertEquals(before, rows.get(id).getTextFr());
        manager.edit(id, texts("x".repeat(2000), null));
    }

    @Test
    void publicViewHidesStaffAccounts() {
        var id = manager.prepare("operator").getId();
        var dto = BulletinDto.publicOf(manager.publish(id, "admin"));
        assertNull(dto.author());
        assertNull(dto.publishedBy());
        assertNotNull(dto.publishedAt());
    }
}
