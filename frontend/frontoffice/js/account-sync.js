/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : frontoffice/js/account-sync.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { api } from '/shared/js/api.js';
import { logout, session } from '/shared/js/auth.js';
import { prefs } from '/shared/js/prefs.js';
import { refreshSubscription } from './notifications.js';
import { RADIUS, loadPrefs, savePrefs } from './preferences.js';
import { mergePrefs, readRemote, samePrefs } from './sync-rules.js';

/**
 * Synchronisation des favoris et du rayon d'alerte avec le compte (GET et PUT /api/me/preferences).
 * L'appareil reste la référence de l'affichage : tout fonctionne sans compte et hors connexion, et
 * les changements en attente partent au retour du réseau. La position n'est jamais envoyée ici.
 *
 * @typedef {'guest'|'syncing'|'synced'|'offline'|'unavailable'|'error'} SyncState
 */

/** Dernier état commun à l'appareil et au compte : {owner, base}. */
const KEY = 'fw.citizen.sync';
/** Attente maximale de la dernière synchronisation avant de fermer la session. */
const SIGN_OUT_MS = 5000;
/** Délai de regroupement des changements rapprochés (curseur du rayon). */
const DEBOUNCE_MS = 800;

/** @type {SyncState} */
let state = 'guest';
let running = null;
let again = false;
let timer = null;

/** @returns {SyncState} état de la synchronisation */
export const syncState = () => state;

/**
 * Change l'état et prévient l'application.
 * @param {SyncState} next nouvel état
 * @param {boolean} [applied=false] vrai si des préférences venues du compte ont été appliquées
 * @returns {SyncState} l'état
 */
function setState(next, applied = false) {
  state = next;
  window.dispatchEvent(new CustomEvent('fw:sync', { detail: { state, applied } }));
  return next;
}

/** @returns {{favorites: string[], radiusKm: number}} préférences partagées présentes sur l'appareil */
function localPrefs() {
  const { favorites, radiusKm } = loadPrefs();
  return { favorites, radiusKm };
}

/**
 * Une synchronisation complète : lecture du compte, fusion, écriture si nécessaire.
 * @returns {Promise<SyncState>} résultat
 */
async function once() {
  const owner = session.user.username;
  const current = () => session.token && session.user?.username === owner;
  setState('syncing');
  try {
    const remote = readRemote(await api('/me/preferences'));
    if (!current()) return setState('guest');
    const before = localPrefs();
    const merged = mergePrefs({ owner, saved: prefs.getJSON(KEY), local: before, remote, defaultRadius: RADIUS.initial });
    savePrefs(merged, { silent: true });
    // « base » = état du compte : si l'envoi échoue, la différence avec l'appareil reste à envoyer.
    prefs.setJSON(KEY, { owner, base: remote });
    if (!samePrefs(merged, remote)) {
      const saved = readRemote(await api('/me/preferences', { method: 'PUT', body: merged }) ?? merged);
      if (!current()) return setState('guest');
      prefs.setJSON(KEY, { owner, base: saved });
      if (samePrefs(localPrefs(), merged)) savePrefs({ ...saved, radiusKm: saved.radiusKm ?? merged.radiusKm }, { silent: true });
      else again = true; // l'utilisateur a changé quelque chose pendant l'envoi
    }
    const after = localPrefs();
    if (after.radiusKm !== before.radiusKm) refreshSubscription().catch(() => false);
    return setState('synced', !samePrefs(before, after));
  } catch (e) {
    if (!current()) return setState('guest');
    if (e.status === 0) return setState('offline');
    return setState(e.status === 404 || e.status === 405 ? 'unavailable' : 'error');
  }
}

/**
 * Synchronise maintenant. Un seul échange à la fois : une demande reçue pendant un échange en
 * déclenche un second à la suite.
 * @returns {Promise<SyncState>} résultat
 */
export function syncPreferences() {
  clearTimeout(timer);
  if (!session.token || !session.user) return Promise.resolve(setState('guest'));
  if (running) {
    again = true;
    return running;
  }
  running = (async () => {
    let result;
    do {
      again = false;
      result = await once();
    } while (again && result === 'synced' && session.token);
    return result;
  })().finally(() => { running = null; });
  return running;
}

/**
 * Déconnexion. Les favoris du compte sont retirés de l'appareil, qui peut être partagé, mais
 * seulement s'ils sont bien enregistrés dans le compte.
 * @returns {Promise<boolean>} vrai si les favoris ont été retirés de l'appareil
 */
export async function signOut() {
  const timeout = new Promise((resolve) => { setTimeout(resolve, SIGN_OUT_MS, 'offline'); });
  const saved = await Promise.race([syncPreferences(), timeout]) === 'synced';
  logout();
  if (saved) {
    savePrefs({ favorites: [], radiusKm: RADIUS.initial }, { silent: true });
    prefs.setJSON(KEY, null);
    refreshSubscription().catch(() => false);
  }
  setState('guest', saved);
  return saved;
}

/** Démarre la synchronisation automatique : changement local, retour du réseau, retour sur l'application. */
export function startAutoSync() {
  window.addEventListener('fw:prefs', () => {
    if (!session.token) return;
    clearTimeout(timer);
    timer = setTimeout(syncPreferences, DEBOUNCE_MS);
  });
  window.addEventListener('online', () => { if (session.token) syncPreferences(); });
  document.addEventListener('visibilitychange', () => { if (!document.hidden && session.token) syncPreferences(); });
  if (session.token) syncPreferences();
}
