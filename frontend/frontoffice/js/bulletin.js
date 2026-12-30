/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : frontoffice/js/bulletin.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { api } from '/shared/js/api.js';
import { dateTime, esc } from '/shared/js/format.js';
import { icon } from '/shared/js/icons.js';
import { loadSnapshot, saveSnapshot } from '/shared/js/offline.js';
import { prefs } from '/shared/js/prefs.js';
import { BULLETIN_LANGS, bulletinText } from '/shared/js/components/bulletin.js';

/**
 * Dernier bulletin publié (GET /api/bulletins, public), en français ou en arabe. Il est mémorisé
 * dans IndexedDB : il reste lisible hors connexion, avec sa date.
 */

const SNAPSHOT_KEY = 'citoyen:bulletin';
const LANG_KEY = 'fw.citizen.lang';
/** Intervalle de relecture (le serveur ne diffuse pas les bulletins par le WebSocket). */
const REFRESH_MS = 5 * 60_000;
/** Au-delà, le bulletin est signalé comme ancien. */
const OLD_MS = 24 * 3_600_000;

/** @returns {'fr'|'ar'} langue choisie pour les bulletins */
const currentLang = () => (prefs.get(LANG_KEY) === 'ar' ? 'ar' : 'fr');

/**
 * Affiche le dernier bulletin dans un conteneur et le tient à jour. Rien n'est affiché s'il n'y
 * en a pas, ou si le serveur ne propose pas encore les bulletins.
 * @param {HTMLElement} box conteneur réservé au bulletin
 * @returns {() => void} nettoyage
 */
export function mountBulletin(box) {
  let bulletin = null;
  let offline = false;
  let destroyed = false;

  /** Dessine le bulletin. */
  function render() {
    if (!bulletin) {
      box.innerHTML = '';
      return;
    }
    const lang = currentLang();
    const old = Date.now() - Date.parse(bulletin.publishedAt) > OLD_MS;
    box.innerHTML = `<section class="c-panel c-bulletin" aria-label="Bulletin FloodWatch">
      <div class="c-bulletin-head"><h2>${icon('Info', 19)}Bulletin</h2>
        <div class="c-lang" role="group" aria-label="Langue du bulletin">${Object.entries(BULLETIN_LANGS).map(([code, l]) => `<button type="button"
          data-lang="${code}" lang="${code}" aria-pressed="${code === lang}">${l.label}</button>`).join('')}</div></div>
      ${bulletinText(bulletin, lang)}
      <p class="c-bulletin-date">Publié le ${esc(dateTime(bulletin.publishedAt))}${offline ? ' · Texte mémorisé sur cet appareil' : ''}</p>
      ${old ? `<p class="c-bulletin-old">${icon('Clock3', 15)}<span>Ce bulletin a plus de 24 heures. Fiez-vous à la situation en cours ci-dessous.</span></p>` : ''}
    </section>`;
  }

  /** Relit le dernier bulletin sur le serveur, sinon sur l'appareil. */
  async function load() {
    try {
      const list = await api('/bulletins');
      if (destroyed) return;
      const latest = (Array.isArray(list) ? list : []).filter((b) => b.publishedAt && (b.textFr || b.textAr))
        .sort((a, b) => Date.parse(b.publishedAt) - Date.parse(a.publishedAt))[0] ?? null;
      const same = !offline && JSON.stringify(latest) === JSON.stringify(bulletin);
      offline = false;
      bulletin = latest;
      saveSnapshot(SNAPSHOT_KEY, bulletin);
      if (!same) render();
    } catch {
      const saved = bulletin ?? (await loadSnapshot(SNAPSHOT_KEY))?.value;
      if (destroyed || !saved) return;
      bulletin = saved;
      offline = true;
      render();
    }
  }

  box.addEventListener('click', (e) => {
    const button = e.target.closest('[data-lang]');
    if (!button) return;
    prefs.set(LANG_KEY, button.dataset.lang);
    render();
    box.querySelector(`button[data-lang="${button.dataset.lang}"]`).focus();
  });
  window.addEventListener('online', load);
  const timer = setInterval(load, REFRESH_MS);
  load();
  return () => {
    destroyed = true;
    clearInterval(timer);
    window.removeEventListener('online', load);
  };
}
