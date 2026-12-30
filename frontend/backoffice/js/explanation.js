/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : front-end
 *  Fichier   : backoffice/js/explanation.js
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Kamoun Ahmed (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2026-12-30          Modifié le : 2026-12-30
 *  Version   : 1.0
 * ============================================================================
 */
import { api } from '/shared/js/api.js';
import { LEVELS, VALUES, esc, num, rainText, time } from '/shared/js/format.js';
import { icon } from '/shared/js/icons.js';

/**
 * Carte « Expliquer la situation » de la fiche station (POST /api/assistant/explain). Le texte vient
 * d'une IA (source « llm ») ou d'un modèle fixe du serveur (« fallback ») : l'origine est toujours
 * indiquée, et les valeurs utilisées sont affichées pour que l'opérateur puisse vérifier.
 */

/** Sans réponse après ce délai, l'attente est abandonnée. */
const TIMEOUT_MS = 20_000;

/** Libellé et mise en forme des valeurs connues ; une valeur inconnue est affichée telle quelle. */
const FACTS = {
  alertLevel: ['Niveau d’alerte', (v) => LEVELS[v]?.label ?? v],
  levelCm: ['Niveau d’eau', (v) => `${num(v)} cm`],
  levelPct: ['Part du niveau critique', (v) => `${num(v, 0)} %`],
  slopeCmPerMin: ['Vitesse de montée', (v) => `${num(v)} cm/min`],
  rain: ['Pluie', (v) => rainText(v)],
  minutesToOverflow: ['Débordement estimé', (v) => `${num(v, 0)} min`],
  barrier: ['Barrière', (v) => VALUES[v] ?? v],
  alertReasons: ['Raisons de l’alerte', (v) => v],
};

/**
 * Liste des valeurs utilisées.
 * @param {object|null} facts valeurs envoyées par le serveur
 * @returns {string} HTML
 */
function factList(facts) {
  const rows = Object.entries(facts ?? {}).filter(([, v]) => v != null && v !== '').map(([key, value]) => {
    const [label, format] = FACTS[key] ?? [key, (v) => (typeof v === 'object' ? JSON.stringify(v) : v)];
    return `<div><dt>${esc(label)}</dt><dd>${esc(format(value))}</dd></div>`;
  });
  return rows.length ? `<h3>Valeurs utilisées</h3><dl class="diag-list">${rows.join('')}</dl>` : '';
}

/**
 * Affiche la carte d'explication dans son propre conteneur (jamais redessiné par la fiche).
 * @param {HTMLElement} box conteneur
 * @param {string} code code de la station
 * @returns {() => void} nettoyage
 */
export function mountExplanation(box, code) {
  let controller = null;
  let destroyed = false;
  box.innerHTML = `<div class="card-header"><h2>${icon('Info', 17)}Comprendre la situation</h2></div>
    <div class="explain-body"><div role="status" data-answer><p class="muted">Obtenez un résumé en français des mesures et des prévisions de cette station.</p></div>
      <button type="button" class="button" data-explain>Expliquer la situation</button></div>`;
  const answer = box.querySelector('[data-answer]');
  const button = box.querySelector('[data-explain]');

  /** Demande l'explication et affiche l'attente, la réponse ou l'erreur. */
  async function explain() {
    controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
    button.disabled = true;
    answer.innerHTML = `<p class="explain-wait">${icon('RefreshCw', 15, 'spin')} Analyse des mesures en cours…</p>`;
    try {
      const reply = await api('/assistant/explain', { method: 'POST', body: { station: code }, signal: controller.signal });
      if (destroyed) return;
      const ai = reply.source === 'llm';
      answer.innerHTML = `<p class="explain-text">${esc(reply.text)}</p>
        <p class="explain-source ${ai ? 'ai' : ''}">${icon(ai ? 'TriangleAlert' : 'Check', 14)}<span>${ai ? 'Texte généré par IA, à vérifier' : 'Texte automatique'} · ${time(reply.generatedAt, true)}</span></p>
        ${factList(reply.facts)}`;
    } catch (e) {
      if (destroyed) return;
      const message = e.name === 'AbortError' ? 'Le serveur met trop de temps à répondre. Réessayez dans un instant.'
        : [404, 405].includes(e.status) ? 'Les explications ne sont pas encore disponibles sur ce serveur.' : e.message;
      answer.innerHTML = `<p class="explain-error">${icon('TriangleAlert', 15)}<span>${esc(message)}</span></p>`;
    } finally {
      clearTimeout(timer);
      button.disabled = false;
      button.textContent = 'Actualiser l’explication';
    }
  }
  button.addEventListener('click', explain);
  return () => {
    destroyed = true;
    controller?.abort();
  };
}
