/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : shared/js/components/bulletin.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { esc } from '../format.js';

/**
 * Texte d'un bulletin (français ou arabe), commun à l'espace citoyen et à l'aperçu du pilotage.
 * Le texte est échappé et ses retours à la ligne sont conservés par la feuille de style ;
 * l'attribut lang choisit la police et la voix des lecteurs d'écran, dir le sens de lecture.
 */

/** Langues d'un bulletin : champ du BulletinDto, sens de lecture et nom affiché. */
export const BULLETIN_LANGS = Object.freeze({
  fr: { field: 'textFr', dir: 'ltr', label: 'Français' },
  ar: { field: 'textAr', dir: 'rtl', label: 'العربية' },
});

/**
 * Bloc de texte d'un bulletin.
 * @param {{textFr?: string, textAr?: string}} bulletin BulletinDto
 * @param {'fr'|'ar'} lang langue
 * @returns {string} HTML
 */
export function bulletinText(bulletin, lang) {
  const { field, dir } = BULLETIN_LANGS[lang];
  return `<div class="fw-bulletin-text" lang="${lang}" dir="${dir}">${esc(bulletin[field] ?? '')}</div>`;
}
