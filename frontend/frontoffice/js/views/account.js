/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : frontoffice/js/views/account.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { refreshProfile, session } from '/shared/js/auth.js';
import { CONFIG } from '/shared/js/config.js';
import { dateTime, esc } from '/shared/js/format.js';
import { icon } from '/shared/js/icons.js';
import { signOut, syncPreferences, syncState } from '../account-sync.js';
import { pageTitle } from '../ui.js';

/**
 * Page « Mon compte » : profil relu sur le serveur (GET /api/auth/me), état de la synchronisation
 * des favoris et du rayon, déconnexion.
 */

/** Texte et icône de chaque état de synchronisation. */
const SYNC = {
  guest: ['Info', 'Vos favoris restent sur cet appareil.'],
  syncing: ['RefreshCw', 'Synchronisation en cours…'],
  synced: ['CircleCheck', 'Vos favoris et votre rayon sont enregistrés dans votre compte.'],
  offline: ['CloudOff', 'Hors connexion : vos changements seront envoyés au retour du réseau.'],
  unavailable: ['Info', 'La synchronisation n’est pas encore disponible sur ce serveur. Vos favoris restent sur cet appareil.'],
  error: ['TriangleAlert', 'La synchronisation a échoué. Vos favoris restent sur cet appareil.'],
};

/**
 * Affiche la page « Mon compte ».
 * @param {HTMLElement} content zone de contenu
 * @param {object} ctx contexte de l'application
 * @returns {() => void} nettoyage
 */
export function mountAccount(content, ctx) {
  let destroyed = false;
  let leaving = false;

  content.innerHTML = `<div class="c-page c-account">
    <button type="button" class="c-back" data-tab="settings">${icon('ArrowLeft', 18)} Retour aux paramètres</button>
    ${pageTitle('VOTRE ESPACE PERSONNEL', 'Mon compte', 'Vos informations et vos favoris synchronisés.', icon('User', 22))}
    <section class="c-panel"><h2>${icon('User', 19)}Mes informations</h2><dl class="c-profile" data-profile></dl>
      <p data-profile-note role="status" hidden></p></section>
    <section class="c-panel"><h2>${icon('Heart', 19)}Mes favoris</h2><p class="c-sync" role="status" data-sync></p>
      <button type="button" class="c-button secondary" data-resync hidden>${icon('RefreshCw', 17)} Réessayer</button></section>
    ${session.isOperator ? `<a class="c-about-button" href="${CONFIG.adminUrl}">${icon('LayoutGrid', 20)}<span>Espace opérateurs (Pilotage)</span>${icon('ChevronRight', 18)}</a>` : ''}
    <button type="button" class="c-button secondary" data-logout>${icon('LogOut', 17)} Se déconnecter</button></div>`;
  const $ = (sel) => content.querySelector(sel);

  /** Affiche le profil connu. */
  function renderProfile() {
    const u = session.user ?? {};
    $('[data-profile]').innerHTML = [
      ['Nom', u.fullName], ['Identifiant', u.username], ['Adresse e-mail', u.email],
      ['Compte créé le', u.createdAt && dateTime(u.createdAt)], ['Dernière connexion', u.lastLoginAt && dateTime(u.lastLoginAt)],
    ].map(([label, value]) => `<div><dt>${label}</dt><dd>${esc(value || 'Non renseigné')}</dd></div>`).join('');
  }

  /** Affiche l'état de la synchronisation. */
  function renderSync() {
    const state = syncState();
    const [name, text] = SYNC[state];
    $('[data-sync]').innerHTML = `${icon(name, 17)}<span>${esc(text)}</span>`;
    $('[data-resync]').hidden = state !== 'error';
  }

  content.addEventListener('click', async (e) => {
    if (e.target.closest('[data-resync]')) syncPreferences();
    const button = e.target.closest('[data-logout]');
    if (!button || leaving) return;
    leaving = true;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    const removed = await signOut();
    ctx.sessionChanged();
    ctx.goTab('map');
    ctx.notice(removed ? 'Vous êtes déconnecté. Vos favoris restent enregistrés dans votre compte.' : 'Vous êtes déconnecté. Vos favoris restent sur cet appareil.');
  });
  window.addEventListener('fw:sync', renderSync);

  renderProfile();
  renderSync();
  refreshProfile().then(() => {
    if (destroyed) return;
    renderProfile();
    ctx.sessionChanged();
  }).catch((e) => {
    if (destroyed || e.status === 401) return; // session expirée : traitée par l'application
    const note = $('[data-profile-note]');
    note.textContent = `${e.message} Informations mémorisées sur cet appareil.`;
    note.hidden = false;
  });
  return () => {
    destroyed = true;
    window.removeEventListener('fw:sync', renderSync);
  };
}
