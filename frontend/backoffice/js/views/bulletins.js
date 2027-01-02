/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : backoffice/js/views/bulletins.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { api } from '/shared/js/api.js';
import { dateTime, esc } from '/shared/js/format.js';
import { icon } from '/shared/js/icons.js';
import { bulletinText } from '/shared/js/components/bulletin.js';
import { confirmDialog } from '/shared/js/components/modal.js';
import { toast, toastError } from '/shared/js/components/toast.js';
import { emptyState, pageHeading } from '../ui.js';

/**
 * Page « Bulletins » : le serveur prépare un brouillon en français et en arabe (POST /api/bulletins) ;
 * une personne le relit, le corrige (PUT) puis le publie (POST …/publish). Rien n'est publié sans
 * cette validation. Liste complète, brouillons compris : GET /api/bulletins?status=all.
 */

/** Textes d'un brouillon quitté sans l'enregistrer (changement de page) : {id, textFr, textAr}. */
let unsaved = null;

/**
 * Affiche la page des bulletins.
 * @param {HTMLElement} main zone principale
 * @returns {() => void} nettoyage
 */
export function mountBulletins(main) {
  let list = [];
  let current = null;
  let busy = false;
  let destroyed = false;

  main.innerHTML = `${pageHeading({
    eyebrow: 'ESPACE DE PILOTAGE', title: 'Bulletins', subtitle: 'Relisez, corrigez et publiez l’information destinée aux citoyens.',
    actions: `<button type="button" class="button primary" data-create>${icon('Plus', 16)} Préparer un bulletin</button>`,
  })}
    <div class="bulletin-layout"><section class="card"><div class="card-header"><h2>${icon('History', 17)}Tous les bulletins</h2></div>
      <div data-list></div></section><section class="card" data-editor></section></div>`;
  const $ = (sel) => main.querySelector(sel);

  /** @returns {{textFr: string, textAr: string}} textes saisis */
  const typed = () => ({ textFr: $('[name=textFr]').value.trim(), textAr: $('[name=textAr]').value.trim() });
  /** @returns {boolean} vrai si le brouillon affiché a des changements non enregistrés */
  const dirty = () => {
    if (current?.status !== 'DRAFT' || !$('[name=textFr]')) return false;
    const t = typed();
    return t.textFr !== (current.textFr ?? '').trim() || t.textAr !== (current.textAr ?? '').trim();
  };

  /** Liste des bulletins, du plus récent au plus ancien. */
  function renderList() {
    $('[data-list]').innerHTML = list.map((b) => `<button type="button" class="bulletin-row ${b.id === current?.id ? 'active' : ''}" data-bulletin="${esc(b.id)}" ${b.id === current?.id ? 'aria-current="true"' : ''}>
      <span class="badge ${b.status === 'PUBLISHED' ? 'green' : 'orange'}">${b.status === 'PUBLISHED' ? 'Publié' : 'Brouillon'}</span>
      <strong>${esc((b.textFr || 'Sans texte').split('\n')[0])}</strong>
      <small>${dateTime(b.publishedAt ?? b.createdAt)}${b.author ? ` · ${esc(b.author)}` : ''}</small></button>`).join('')
      || '<p class="list-empty">Aucun bulletin pour le moment.</p>';
  }

  /** Aperçu tel que le citoyen le verra. */
  function renderPreview() {
    const texts = current.status === 'DRAFT' ? typed() : current;
    $('[data-preview]').innerHTML = `${bulletinText(texts, 'fr')}${bulletinText(texts, 'ar')}`;
  }

  /** Éditeur d'un brouillon, ou lecture d'un bulletin publié. */
  function renderEditor() {
    const box = $('[data-editor]');
    if (!current) {
      box.innerHTML = emptyState('Préparez un bulletin ou choisissez-en un dans la liste.', 'Aucun bulletin ouvert');
      return;
    }
    const draft = current.status === 'DRAFT';
    const texts = unsaved?.id === current.id ? unsaved : current;
    box.innerHTML = `<div class="card-header"><h2>${icon(draft ? 'Pencil' : 'Check', 17)}${draft ? 'Relire le brouillon' : `Publié le ${dateTime(current.publishedAt)}`}</h2></div>
      <div class="bulletin-body">
      ${draft ? `<p class="warning-note info">${icon('Info', 17)}<span>Brouillon préparé automatiquement. Faites relire le texte arabe par une personne qui parle arabe avant de publier.</span></p>
        <form novalidate><label class="form-label">Texte français<textarea name="textFr" lang="fr" rows="7" maxlength="2000">${esc(texts.textFr)}</textarea></label>
          <label class="form-label">Texte arabe<textarea name="textAr" lang="ar" dir="rtl" rows="7" maxlength="2000">${esc(texts.textAr)}</textarea></label></form>` : ''}
      <h3>Aperçu</h3><div class="bulletin-preview" data-preview></div>
      ${draft ? `<p class="red-text bulletin-error" role="alert" data-error hidden></p><div class="modal-actions">
        <button type="button" class="button" data-save>Enregistrer le brouillon</button>
        <button type="button" class="button primary" data-publish>Publier ${icon('ArrowRight', 15)}</button></div>` : ''}</div>`;
    renderPreview();
  }

  /**
   * Remplace le bulletin dans la liste et l'affiche.
   * @param {object} bulletin BulletinDto renvoyé par le serveur
   */
  function show(bulletin) {
    unsaved = null;
    current = bulletin;
    list = [bulletin, ...list.filter((b) => b.id !== bulletin.id)]
      .sort((a, b) => Date.parse(b.publishedAt ?? b.createdAt) - Date.parse(a.publishedAt ?? a.createdAt));
    renderList();
    renderEditor();
  }

  /** @returns {Promise<boolean>} vrai si l'on peut quitter le brouillon affiché */
  async function canLeave() {
    return !dirty() || confirmDialog({ title: 'Abandonner les modifications ?', danger: true, confirmLabel: 'Abandonner', message: 'Le brouillon ouvert a des changements non enregistrés.' });
  }

  /**
   * Exécute une action serveur, une seule à la fois.
   * @param {() => Promise<void>} action action
   */
  async function run(action) {
    if (busy) return;
    busy = true;
    main.querySelectorAll('[data-create],[data-save],[data-publish]').forEach((b) => { b.disabled = true; });
    try {
      await action();
    } catch (e) {
      if (!destroyed) toastError([404, 405].includes(e.status) ? 'Les bulletins ne sont pas encore disponibles sur ce serveur.' : e);
    }
    busy = false;
    main.querySelectorAll('[data-create],[data-save],[data-publish]').forEach((b) => { b.disabled = false; });
  }

  /** Enregistre le brouillon s'il a changé. */
  async function save() {
    if (!dirty()) return;
    const saved = await api(`/bulletins/${encodeURIComponent(current.id)}`, { method: 'PUT', body: typed() });
    if (!destroyed) show(saved);
  }

  /** Enregistre puis publie, après confirmation. */
  async function publish() {
    const error = $('[data-error]');
    const { textFr, textAr } = typed();
    error.hidden = !!textFr && !!textAr;
    error.textContent = 'Les textes français et arabe sont tous les deux obligatoires.';
    if (!textFr || !textAr) return;
    if (!await confirmDialog({ title: 'Publier ce bulletin ?', confirmLabel: 'Publier', message: 'Il sera visible par tous les citoyens et ne pourra plus être modifié. Le texte arabe a-t-il été relu ?' })) return;
    await run(async () => {
      await save();
      const published = await api(`/bulletins/${encodeURIComponent(current.id)}/publish`, { method: 'POST' });
      if (destroyed) return;
      show(published);
      toast('Bulletin publié dans l’espace citoyen.');
    });
  }

  main.addEventListener('input', () => renderPreview());
  main.addEventListener('click', async (e) => {
    const row = e.target.closest('[data-bulletin]');
    if (row && row.dataset.bulletin !== current?.id && !busy && await canLeave()) {
      unsaved = null;
      current = list.find((b) => b.id === row.dataset.bulletin) ?? null;
      renderList();
      renderEditor();
    }
    if (e.target.closest('[data-create]') && await canLeave()) run(async () => { const b = await api('/bulletins', { method: 'POST' }); if (!destroyed) show(b); });
    if (e.target.closest('[data-save]')) run(async () => { await save(); toast('Brouillon enregistré.'); });
    if (e.target.closest('[data-publish]')) publish();
  });
  /**
   * Prévient avant de fermer l'onglet avec un brouillon modifié.
   * @param {BeforeUnloadEvent} e événement
   */
  const onUnload = (e) => { if (dirty()) e.preventDefault(); };
  window.addEventListener('beforeunload', onUnload);

  renderList();
  renderEditor();
  run(async () => {
    const all = await api('/bulletins?status=all');
    if (destroyed) return;
    list = all.sort((a, b) => Date.parse(b.publishedAt ?? b.createdAt) - Date.parse(a.publishedAt ?? a.createdAt));
    current = list.find((b) => b.id === unsaved?.id) ?? list.find((b) => b.status === 'DRAFT') ?? null;
    renderList();
    renderEditor();
  });
  return () => {
    unsaved = dirty() ? { id: current.id, ...typed() } : null;
    destroyed = true;
    window.removeEventListener('beforeunload', onUnload);
  };
}
