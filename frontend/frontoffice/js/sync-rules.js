/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : frontoffice/js/sync-rules.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */

/**
 * Règles de fusion des préférences entre l'appareil et le compte (fonctions pures, testées par
 * tests/sync-rules.test.mjs). La fusion compare trois états : ce que l'appareil contient, ce que
 * le compte contient, et « base », le dernier état commun aux deux. Elle distingue ainsi un favori
 * ajouté ailleurs (à garder) d'un favori retiré ici (à retirer aussi du compte).
 *
 * @typedef {{favorites: string[], radiusKm: number|null}} SharedPrefs
 */

/** État commun avant la toute première synchronisation. */
const EMPTY = Object.freeze({ favorites: [], radiusKm: null });

/**
 * Lit une réponse de GET /api/me/preferences sans lui faire confiance.
 * @param {*} data corps JSON
 * @returns {SharedPrefs} préférences du compte
 */
export function readRemote(data) {
  const favorites = Array.isArray(data?.favorites) ? data.favorites.filter((c) => typeof c === 'string') : [];
  return { favorites: [...new Set(favorites)], radiusKm: Number.isFinite(data?.radiusKm) ? data.radiusKm : null };
}

/**
 * Compare deux jeux de préférences (l'ordre des favoris ne compte pas).
 * @param {SharedPrefs} a premier jeu
 * @param {SharedPrefs} b second jeu
 * @returns {boolean} vrai s'ils sont équivalents
 */
export function samePrefs(a, b) {
  return a.radiusKm === b.radiusKm && a.favorites.length === b.favorites.length && a.favorites.every((c) => b.favorites.includes(c));
}

/**
 * Calcule les préférences à appliquer à l'appareil et au compte.
 * @param {object} state
 * @param {string} state.owner identifiant du compte connecté
 * @param {{owner: string, base: SharedPrefs}|null} state.saved dernière synchronisation de l'appareil
 * @param {SharedPrefs} state.local préférences de l'appareil
 * @param {SharedPrefs} state.remote préférences du compte
 * @param {number} state.defaultRadius rayon utilisé si aucun des deux côtés n'en impose un
 * @returns {{favorites: string[], radiusKm: number}} préférences fusionnées
 */
export function mergePrefs({ owner, saved, local, remote, defaultRadius }) {
  // Les données de l'appareil viennent du compte de quelqu'un d'autre : elles ne sont jamais reprises.
  if (saved && saved.owner !== owner) return { favorites: [...remote.favorites], radiusKm: remote.radiusKm ?? defaultRadius };
  const base = saved?.base ?? EMPTY;
  const removedHere = base.favorites.filter((c) => !local.favorites.includes(c));
  const addedHere = local.favorites.filter((c) => !base.favorites.includes(c));
  const favorites = [...new Set([...remote.favorites, ...addedHere])].filter((c) => !removedHere.includes(c));
  const changedHere = base.radiusKm != null && local.radiusKm !== base.radiusKm;
  return { favorites, radiusKm: (changedHere ? local.radiusKm : remote.radiusKm ?? local.radiusKm) ?? defaultRadius };
}
