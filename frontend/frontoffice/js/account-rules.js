/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : frontoffice/js/account-rules.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */

/**
 * Contrôles du formulaire d'inscription (fonctions pures, testées par tests/account-rules.test.mjs).
 * Ils évitent un aller-retour inutile ; le serveur refait toujours ses propres contrôles et
 * attribue lui-même le rôle CITIZEN : aucun rôle n'est envoyé par le navigateur.
 */

/** Longueur minimale du mot de passe (même règle que UserResource côté serveur). */
export const PASSWORD_MIN = 8;

/** Identifiant : 3 à 50 lettres sans accent, chiffres, points, tirets ou soulignés. */
const USERNAME = /^[A-Za-z0-9._-]{3,50}$/;
/** Forme générale d'une adresse e-mail (sa validité réelle n'est pas vérifiable ici). */
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

/**
 * Prépare le corps de POST /api/auth/register : espaces retirés, sauf dans le mot de passe.
 * @param {{fullName?: string, username?: string, email?: string, password?: string}} form saisie
 * @returns {{fullName: string, username: string, email: string, password: string}} corps de la requête
 */
export function registrationBody(form) {
  const text = (v) => String(v ?? '').trim();
  return { fullName: text(form.fullName), username: text(form.username), email: text(form.email), password: String(form.password ?? '') };
}

/**
 * Vérifie la saisie.
 * @param {{fullName?: string, username?: string, email?: string, password?: string, confirm?: string}} form saisie
 * @returns {Object<string, string>} message par champ en erreur (objet vide si tout est correct)
 */
export function registrationErrors(form) {
  const body = registrationBody(form);
  const errors = {};
  if (!body.fullName) errors.fullName = 'Indiquez votre nom complet.';
  if (!body.username) errors.username = 'Choisissez un identifiant.';
  else if (!USERNAME.test(body.username)) errors.username = 'De 3 à 50 caractères : lettres sans accent, chiffres, point, tiret.';
  if (!body.email) errors.email = 'Indiquez votre adresse e-mail.';
  else if (!EMAIL.test(body.email)) errors.email = 'Adresse e-mail incomplète, par exemple nom@exemple.tn.';
  if (body.password.length < PASSWORD_MIN) errors.password = `Au moins ${PASSWORD_MIN} caractères.`;
  if (String(form.confirm ?? '') !== body.password) errors.confirm = 'Les deux mots de passe sont différents.';
  return errors;
}
