// Tests de la fusion des préférences. Lancer : node --test "frontend/tests/*.test.mjs"
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { mergePrefs, readRemote, samePrefs } from '../frontoffice/js/sync-rules.js';

const p = (favorites, radiusKm = 5) => ({ favorites, radiusKm });
const merge = (o) => mergePrefs({ owner: 'leila', saved: null, defaultRadius: 5, ...o });

test('première connexion : les favoris de l’appareil et du compte sont réunis sans doublon', () => {
  assert.deepEqual(merge({ local: p(['a', 'b']), remote: p(['b', 'c'], 8) }), p(['b', 'c', 'a'], 8));
});

test('première connexion avec un compte neuf : le rayon de l’appareil est gardé', () => {
  assert.equal(merge({ local: p([], 9), remote: p([], null) }).radiusKm, 9);
});

test('un favori ajouté sur un autre appareil arrive ici', () => {
  const saved = { owner: 'leila', base: p(['a']) };
  assert.deepEqual(merge({ saved, local: p(['a']), remote: p(['a', 'b']) }).favorites, ['a', 'b']);
});

test('un favori retiré ici ne revient pas du compte', () => {
  const saved = { owner: 'leila', base: p(['a', 'b']) };
  assert.deepEqual(merge({ saved, local: p(['b']), remote: p(['a', 'b']) }).favorites, ['b']);
});

test('un favori retiré ailleurs disparaît aussi ici', () => {
  const saved = { owner: 'leila', base: p(['a', 'b']) };
  assert.deepEqual(merge({ saved, local: p(['a', 'b']), remote: p(['b']) }).favorites, ['b']);
});

test('des changements faits des deux côtés sont tous gardés', () => {
  const saved = { owner: 'leila', base: p(['a', 'b']) };
  assert.deepEqual(merge({ saved, local: p(['b', 'x']), remote: p(['a', 'b', 'y']) }).favorites, ['b', 'y', 'x']);
});

test('rayon : le changement local gagne, sinon la valeur du compte s’applique', () => {
  const saved = { owner: 'leila', base: p([], 5) };
  assert.equal(merge({ saved, local: p([], 7), remote: p([], 5) }).radiusKm, 7);
  assert.equal(merge({ saved, local: p([], 5), remote: p([], 3) }).radiusKm, 3);
});

test('les favoris d’un autre compte ne sont jamais repris', () => {
  const saved = { owner: 'sami', base: p(['a']) };
  assert.deepEqual(merge({ saved, local: p(['a', 'secret'], 9), remote: p(['c'], null) }), p(['c'], 5));
});

test('une réponse du serveur mal formée ne casse rien', () => {
  assert.deepEqual(readRemote(null), p([], null));
  assert.deepEqual(readRemote({ favorites: ['a', 3, 'a'], radiusKm: 'x' }), p(['a'], null));
});

test('l’ordre des favoris ne compte pas dans la comparaison', () => {
  assert.ok(samePrefs(p(['a', 'b']), p(['b', 'a'])));
  assert.ok(!samePrefs(p(['a']), p(['b'])));
});
