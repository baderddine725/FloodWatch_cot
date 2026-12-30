// Tests des contrôles d'inscription. Lancer : node --test "frontend/tests/*.test.mjs"
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { registrationBody, registrationErrors } from '../frontoffice/js/account-rules.js';

const VALID = { fullName: 'Leila Ben Ali', username: 'leila.b', email: 'leila@exemple.tn', password: 'motdepasse', confirm: 'motdepasse' };

test('une saisie correcte ne produit aucune erreur', () => {
  assert.deepEqual(registrationErrors(VALID), {});
});

test('un formulaire vide signale chaque champ obligatoire', () => {
  assert.deepEqual(Object.keys(registrationErrors({})).sort(), ['email', 'fullName', 'password', 'username']);
});

test('le mot de passe doit avoir 8 caractères et être confirmé', () => {
  assert.ok(registrationErrors({ ...VALID, password: '1234567', confirm: '1234567' }).password);
  assert.equal(registrationErrors({ ...VALID, password: '12345678', confirm: '12345678' }).password, undefined);
  assert.ok(registrationErrors({ ...VALID, confirm: 'autre-chose' }).confirm);
});

test('identifiants et adresses mal formés sont refusés', () => {
  for (const username of ['ab', 'avec espace', 'é-accent', '<script>', 'x'.repeat(51)]) {
    assert.ok(registrationErrors({ ...VALID, username }).username, username);
  }
  for (const email of ['leila', 'leila@', 'leila@exemple', 'a b@exemple.tn']) {
    assert.ok(registrationErrors({ ...VALID, email }).email, email);
  }
});

test('le corps envoyé ne contient jamais de rôle et garde les espaces du mot de passe', () => {
  const body = registrationBody({ ...VALID, username: '  leila.b ', password: ' avec espaces ', roles: ['ADMIN'] });
  assert.deepEqual(Object.keys(body).sort(), ['email', 'fullName', 'password', 'username']);
  assert.equal(body.username, 'leila.b');
  assert.equal(body.password, ' avec espaces ');
});
