/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : frontoffice/js/views/auth.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { login, register } from '/shared/js/auth.js';
import { demo } from '/shared/js/config.js';
import { esc } from '/shared/js/format.js';
import { icon } from '/shared/js/icons.js';
import { PASSWORD_MIN, registrationBody, registrationErrors } from '../account-rules.js';
import { syncPreferences } from '../account-sync.js';
import { pageTitle } from '../ui.js';

/**
 * Écrans « Se connecter » et « Créer un compte » du citoyen. Le compte est facultatif : il sert
 * seulement à retrouver ses favoris et son rayon sur un autre appareil. La carte et les alertes
 * restent accessibles sans compte.
 */

/** Champ correspondant à un refus du serveur (message brut, en anglais). */
const SERVER_FIELDS = [[/username/i, 'username'], [/email/i, 'email'], [/password/i, 'password']];

/**
 * Champ de formulaire : libellé, aide, et message d'erreur relié au champ pour les lecteurs d'écran.
 * @param {object} options
 * @param {string} options.name nom du champ
 * @param {string} options.label libellé
 * @param {string} options.autocomplete valeur de l'attribut autocomplete
 * @param {string} [options.type='text'] type du champ (« password » ajoute le bouton Afficher)
 * @param {string} [options.hint=''] aide affichée sous le champ
 * @param {string} [options.attrs=''] attributs HTML supplémentaires (constantes de ce module)
 * @returns {string} HTML
 */
function field({ name, label, autocomplete, type = 'text', hint = '', attrs = '' }) {
  const id = `account-${name}`;
  return `<div class="c-field"><label for="${id}">${esc(label)}</label>
    <div class="c-field-box"><input id="${id}" name="${name}" type="${type}" autocomplete="${autocomplete}" required ${attrs}
      aria-describedby="${hint ? `${id}-hint ` : ''}${id}-error">
      ${type === 'password' ? `<button type="button" data-reveal="${id}" aria-pressed="false" aria-label="Afficher : ${esc(label.toLowerCase())}">Afficher</button>` : ''}</div>
    ${hint ? `<small id="${id}-hint">${esc(hint)}</small>` : ''}
    <p class="c-field-error" id="${id}-error" data-error="${name}" hidden></p></div>`;
}

/**
 * Affiche les erreurs sous les champs et place le curseur sur le premier champ à corriger.
 * @param {HTMLFormElement} form formulaire
 * @param {Object<string, string>} errors message par champ
 */
function showErrors(form, errors) {
  form.querySelectorAll('[data-error]').forEach((p) => {
    const message = errors[p.dataset.error];
    p.textContent = message ?? '';
    p.hidden = !message;
    const input = form.elements[p.dataset.error];
    if (message) input.setAttribute('aria-invalid', 'true');
    else input.removeAttribute('aria-invalid');
  });
  form.querySelector('[aria-invalid]')?.focus();
}

/**
 * Comportement commun : bouton Afficher, envoi unique, message général.
 * @param {HTMLElement} content zone de contenu
 * @param {(form: HTMLFormElement) => Promise<void>} submit envoi du formulaire
 */
function wire(content, submit) {
  const form = content.querySelector('form');
  const box = form.querySelector('[data-form-error]');
  const button = form.querySelector('[type=submit]');
  content.addEventListener('click', (e) => {
    const reveal = e.target.closest('[data-reveal]');
    if (!reveal) return;
    const input = document.getElementById(reveal.dataset.reveal);
    const show = input.type === 'password';
    input.type = show ? 'text' : 'password';
    reveal.textContent = show ? 'Masquer' : 'Afficher';
    reveal.setAttribute('aria-pressed', String(show));
  });
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (button.disabled) return;
    box.hidden = true;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    try {
      await submit(form);
    } catch (error) {
      const name = [400, 409].includes(error.status) && SERVER_FIELDS.find(([re, f]) => re.test(error.serverMessage ?? '') && form.elements[f])?.[1];
      if (name) showErrors(form, { [name]: error.message });
      else {
        box.textContent = error.message;
        box.hidden = false;
      }
    } finally {
      button.disabled = false;
      button.removeAttribute('aria-busy');
    }
  });
}

/**
 * Suite d'une connexion réussie : en-tête à jour, récupération des favoris, page « Mon compte ».
 * @param {object} ctx contexte de l'application
 * @param {object} user utilisateur connecté (UserDto)
 */
function welcome(ctx, user) {
  ctx.sessionChanged();
  syncPreferences();
  ctx.goTab('account');
  ctx.notice(`Bienvenue, ${user.fullName || user.username}.`);
}

const BACK = `<button type="button" class="c-back" data-tab="settings">${icon('ArrowLeft', 18)} Retour aux paramètres</button>`;

/**
 * Affiche l'écran « Se connecter ».
 * @param {HTMLElement} content zone de contenu
 * @param {object} ctx contexte de l'application
 * @param {string|null} [notice] message au-dessus du formulaire (session expirée, compte créé)
 * @returns {() => void} nettoyage
 */
export function mountLogin(content, ctx, notice = null) {
  content.innerHTML = `<div class="c-page c-account">${BACK}
    ${pageTitle('VOTRE ESPACE PERSONNEL', 'Se connecter', 'Retrouvez vos favoris et votre rayon d’alerte sur tous vos appareils.', icon('User', 22))}
    ${notice ? `<p class="c-form-note" role="status">${icon('Info', 17)}<span>${esc(notice)}</span></p>` : ''}
    <form class="c-panel c-form" novalidate>
      ${field({ name: 'username', label: 'Identifiant', autocomplete: 'username', attrs: 'autocapitalize="none" spellcheck="false"' })}
      ${field({ name: 'password', label: 'Mot de passe', type: 'password', autocomplete: 'current-password' })}
      <p class="c-form-error" role="alert" data-form-error hidden></p>
      <button type="submit" class="c-button">Se connecter ${icon('ArrowRight', 17)}</button>
    </form>
    <p class="c-form-switch">Pas encore de compte ? <a href="#register">Créer un compte</a></p>
    ${demo.active ? '<p class="c-data-disclaimer">Démonstration : le compte créé est gardé en mémoire et disparaît au rechargement de la page.</p>' : ''}
    <p class="c-data-disclaimer">La carte et les alertes restent accessibles sans compte.</p></div>`;
  wire(content, async (form) => {
    const username = form.elements.username.value.trim();
    const password = form.elements.password.value;
    const errors = {};
    if (!username) errors.username = 'Saisissez votre identifiant.';
    if (!password) errors.password = 'Saisissez votre mot de passe.';
    showErrors(form, errors);
    if (username && password) welcome(ctx, await login(username, password));
  });
  return () => {};
}

/**
 * Affiche l'écran « Créer un compte ».
 * @param {HTMLElement} content zone de contenu
 * @param {object} ctx contexte de l'application
 * @returns {() => void} nettoyage
 */
export function mountRegister(content, ctx) {
  content.innerHTML = `<div class="c-page c-account">${BACK}
    ${pageTitle('VOTRE ESPACE PERSONNEL', 'Créer un compte', 'Un compte gratuit pour garder vos favoris d’un appareil à l’autre.', icon('User', 22))}
    <form class="c-panel c-form" novalidate>
      ${field({ name: 'fullName', label: 'Nom complet', autocomplete: 'name', attrs: 'maxlength="100"' })}
      ${field({ name: 'username', label: 'Identifiant', autocomplete: 'username', hint: 'Lettres sans accent, chiffres, point ou tiret. Exemple : sami.ariana', attrs: 'maxlength="50" autocapitalize="none" spellcheck="false"' })}
      ${field({ name: 'email', label: 'Adresse e-mail', type: 'email', autocomplete: 'email', attrs: 'maxlength="150" autocapitalize="none" spellcheck="false"' })}
      ${field({ name: 'password', label: 'Mot de passe', type: 'password', autocomplete: 'new-password', hint: `Au moins ${PASSWORD_MIN} caractères.` })}
      ${field({ name: 'confirm', label: 'Confirmer le mot de passe', type: 'password', autocomplete: 'new-password' })}
      <p class="c-form-error" role="alert" data-form-error hidden></p>
      <button type="submit" class="c-button">Créer mon compte ${icon('ArrowRight', 17)}</button>
    </form>
    <p class="c-form-switch">Déjà inscrit ? <a href="#login">Se connecter</a></p>
    <p class="c-data-disclaimer">Le compte enregistre votre nom, votre e-mail, vos favoris et votre rayon d’alerte. Votre position n’y est jamais enregistrée.</p></div>`;
  wire(content, async (form) => {
    const values = Object.fromEntries(new FormData(form));
    const errors = registrationErrors(values);
    showErrors(form, errors);
    if (Object.keys(errors).length) return;
    const account = registrationBody(values);
    await register(account);
    let user;
    try {
      user = await login(account.username, account.password);
    } catch {
      ctx.askLogin('Votre compte est créé. Connectez-vous pour continuer.');
      return;
    }
    welcome(ctx, user);
  });
  return () => {};
}
