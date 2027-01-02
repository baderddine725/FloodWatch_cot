/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : backoffice/js/views/simulation.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { api } from '/shared/js/api.js';
import { VALUES, dateTime, duration, esc, isSimulated, levelOf, num, rainText } from '/shared/js/format.js';
import { icon } from '/shared/js/icons.js';
import { badge } from '/shared/js/components/badge.js';
import { confirmDialog } from '/shared/js/components/modal.js';
import { toast, toastError } from '/shared/js/components/toast.js';
import { emptyState, onFrame, pageHeading } from '../ui.js';

/**
 * Page « Simulation » (administrateurs) : lance un scénario de pluie sur les stations simulées
 * (POST /api/simulation/scenario) et montre en direct leur niveau, leur alerte et leur barrière.
 * Le serveur choisit les stations visées et refuse les vraies ; ce filtre n'est jamais fait ici.
 */

/** Scénarios du simulateur (backend/simulator/fwsim/scenarios.py). « flood » demande une confirmation. */
const SCENARIOS = [
  { id: 'calm', label: 'Temps calme', icon: 'Sun', text: 'Aucune pluie. Le niveau redescend peu à peu.', expect: 'Vert' },
  { id: 'drizzle', label: 'Pluie faible', icon: 'Droplets', text: 'Pluie continue de faible intensité.', expect: 'Jaune' },
  { id: 'storm', label: 'Orage', icon: 'Waves', text: 'La pluie monte pendant 1 min, dure 4 min, puis s’arrête.', expect: 'Jaune, orange, puis rouge', flood: true },
  { id: 'flash', label: 'Crue éclair', icon: 'Zap', text: 'Pluie maximale soudaine pendant moins de 4 min.', expect: 'Rouge très rapidement', flood: true },
  { id: 'fault', label: 'Capteur en panne', icon: 'Gauge', text: 'Le capteur de niveau ne répond plus après 1 min.', expect: 'Alerte « Défaut du capteur »', flood: true },
  { id: 'season', label: 'Saison des pluies', icon: 'Cloud', text: 'Orages, averses et éclaircies en boucle. C’est le mode habituel.', expect: 'Tous les niveaux, en alternance' },
];

/** Dernier scénario demandé depuis ce navigateur (conservé quand on change de page). */
let last = null;

/**
 * Affiche la page Simulation.
 * @param {HTMLElement} main zone principale
 * @param {object} ctx contexte de l'application
 * @returns {() => void} nettoyage
 */
export function mountSimulation(main, ctx) {
  const { store } = ctx;
  let busy = false;
  let destroyed = false;

  main.innerHTML = `${pageHeading({
    eyebrow: 'ESPACE DE PILOTAGE', title: 'Simulation', subtitle: 'Déclenchez une crue sur les stations simulées et suivez la réaction du système.',
    actions: `<button type="button" class="button primary" data-scenario="season">${icon('RefreshCw', 15)} Retour à la normale</button>`,
  })}
    <div data-notes></div>
    <p class="sim-last" role="status" data-last></p>
    <div class="sim-grid">${SCENARIOS.map((s) => `<section class="card sim-card" data-card="${s.id}">
      <h2>${icon(s.icon, 18)}${esc(s.label)}</h2><p>${esc(s.text)}</p>
      <p class="sim-expect"><strong>Niveau attendu :</strong> ${esc(s.expect)}</p>
      <button type="button" class="button ${s.flood ? 'danger' : ''}" data-scenario="${s.id}" aria-label="Lancer le scénario ${esc(s.label)}">Lancer ${icon('ArrowRight', 14)}</button></section>`).join('')}</div>
    <section class="card table-card"><div class="table-toolbar"><div><h2>Stations simulées <span class="neutral-count" data-total></span></h2>
      <p class="muted">État en direct</p></div></div>
      <div class="table-scroll"><table><thead><tr><th>Station</th><th>Alerte</th><th>Niveau d’eau</th><th>Pluie</th><th>Barrière</th></tr></thead>
        <tbody data-rows></tbody></table><div data-empty></div></div></section>`;
  const $ = (sel) => main.querySelector(sel);

  /** Met à jour les avertissements, les boutons et le tableau. */
  const render = onFrame(() => {
    if (destroyed) return;
    const all = [...store.state.stations.values()].sort((a, b) => a.name.localeCompare(b.name, 'fr'));
    const simulated = all.filter(isSimulated);
    const real = all.filter((s) => !isSimulated(s));
    const manual = simulated.filter((s) => s.controlMode === 'MANUAL');
    const names = (list) => list.map((s) => s.name).join(', ');
    const notes = [
      !ctx.canAct() && 'Hors connexion : les scénarios seront disponibles au retour du réseau.',
      manual.length && `En mode manuel, la barrière ne se ferme pas toute seule : ${names(manual)}. Repassez en mode automatique pour montrer la fermeture.`,
      real.length && `Stations réelles, non concernées par la simulation : ${names(real)}.`,
    ].filter(Boolean);
    $('[data-notes]').innerHTML = notes.map((n) => `<p class="warning-note">${icon('Info', 17)}<span>${esc(n)}</span></p>`).join('');
    $('[data-last]').textContent = last ? `Dernier scénario demandé : ${last.label}, il y a ${duration(last.at)} (${dateTime(last.at)}).` : 'Aucun scénario demandé depuis cette page.';
    main.querySelectorAll('[data-card]').forEach((c) => c.classList.toggle('chosen', c.dataset.card === last?.id));
    main.querySelectorAll('[data-scenario]').forEach((b) => { b.disabled = busy || !simulated.length || !ctx.canAct(); });
    $('[data-total]').textContent = simulated.length;
    $('[data-rows]').innerHTML = simulated.map((s) => `<tr>
      <td><button type="button" class="table-link" data-open-station="${esc(s.code)}">${esc(s.name)}</button><small class="mono">${esc(s.code)}</small></td>
      <td>${badge(levelOf(s))}${s.sensorFault ? '<small class="red-text">Capteur défaillant</small>' : ''}</td>
      <td>${s.levelPct == null ? '—' : `${num(s.levelPct, 0)} %<small>${num(s.levelCm)} cm</small>`}</td>
      <td>${rainText(s.rain)}</td>
      <td><span class="sim-state">${esc(VALUES[s.barrier] ?? 'inconnue')}</span>${s.controlMode === 'MANUAL' ? '<small class="manual-tag">Mode manuel</small>' : ''}</td></tr>`).join('');
    $('[data-empty]').innerHTML = simulated.length ? '' : emptyState('Démarrez le simulateur sur le serveur pour utiliser cette page.', 'Aucune station simulée');
  });

  /**
   * Demande un scénario au serveur.
   * @param {{id: string, label: string, flood?: boolean}} scenario scénario choisi
   */
  async function launch(scenario) {
    if (scenario.flood && !await confirmDialog({
      title: `Lancer « ${scenario.label} » ?`, danger: true, confirmLabel: 'Lancer la simulation',
      message: 'De vraies alertes seront créées. Les opérateurs et les citoyens abonnés recevront des notifications, et les barrières simulées se fermeront.',
    })) return;
    busy = true;
    render();
    try {
      const reply = await api('/simulation/scenario', { method: 'POST', body: { scenario: scenario.id } });
      const n = reply?.stations?.length;
      last = { id: scenario.id, label: scenario.label, at: new Date().toISOString() };
      toast(`Scénario « ${scenario.label} » demandé${n ? ` à ${n} station${n > 1 ? 's' : ''}` : ''}.`);
    } catch (e) {
      toastError([404, 405].includes(e.status) ? 'La simulation n’est pas encore disponible sur ce serveur.' : e);
    }
    busy = false;
    render();
  }

  main.addEventListener('click', (e) => {
    const button = e.target.closest('[data-scenario]');
    if (button && !button.disabled) launch(SCENARIOS.find((s) => s.id === button.dataset.scenario));
  });

  render();
  const unsubscribers = [store.subscribe('stations', render), store.subscribe('live', render)];
  const timer = setInterval(render, 5000);
  return () => {
    destroyed = true;
    clearInterval(timer);
    unsubscribers.forEach((fn) => fn());
  };
}
