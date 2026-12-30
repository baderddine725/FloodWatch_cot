<!--
 ============================================================================
  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
  Couche    : front-end
  Fichier   : frontend/README.md
  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
  Auteur    : Kamoun Ahmed
  Créé le   : 2026-11-03          Modifié le : 2026-11-14
  Version   : 2.0
 ============================================================================
-->
# FloodWatch – front-office et back-office

Deux Progressive Web Apps en **HTML5, CSS3 et JavaScript (modules ES natifs)**, sans framework,
sans dépendance npm et sans étape de build. Le design reprend la maquette Figma (`figma_ai_demo/`,
non versionnée) ; toutes les données viennent du middleware Jakarta EE et du flux temps réel.

Les deux parties sont **servies par WildFly** (hôtes virtuels Undertow, voir
`middleware/wildfly/add-host.cli`), chacune à la racine de son propre nom DNS :

| Partie | URL | Public | Rôle |
|---|---|---|---|
| **front-office** (`frontoffice/`) | `https://www.<domaine>/` | tout le monde, compte facultatif | état des routes, alertes dans un rayon, bulletin FR/AR, favoris (synchronisés avec un compte), notifications |
| **back-office** (`backoffice/`) | `https://admin.<domaine>/` | `OPERATOR`, `ADMIN` | supervision, alertes et acquittement, commandes, historique, bulletins, configuration, simulation (`ADMIN`) |

Chaque partie a son manifeste (`manifest.webmanifest`, `theme_color #0B4F8A`), son Service Worker de
portée `/` sur son propre nom, et s'installe indépendamment. Comme les origines sont distinctes, les
deux Service Workers et les deux stockages locaux ne se marchent plus jamais sur les pieds.

Les appels partent vers deux autres origines : `https://api.<domaine>/api` pour les données et
`https://iam.<domaine>/api/auth/**` pour l'authentification. `shared/js/config.js` déduit ces
origines du nom d'hôte courant (aucun domaine codé en dur) et `shared/js/api.js` choisit la bonne
selon le chemin appelé.

## Arborescence

```
frontend/
  shared/                  code commun aux deux parties, publié sous /shared/ par les DEUX
                           hôtes virtuels (un seul exemplaire sur le disque)
    css/base.css           remise à zéro, police Inter locale, intégration Leaflet
    css/charte.css         charte de la maquette Figma (index.css sans Tailwind)
    js/config.js           déduction des 4 origines (www/admin/api/iam), mode démo, ?perf=1
    js/api.js              client REST : Bearer JWT, If-Match/ETag, erreurs en français,
                           routage /auth/** vers iam.<domaine>
    js/auth.js             inscription, login, /auth/me, rôles, échéance du jeton
    js/realtime.js         WSS /ws/live (?token=), reconnexion à délai croissant, mesure de latence
    js/store.js            état observable (patron Observer) alimenté par REST + WebSocket
    js/push.js             clé VAPID, PushManager.subscribe, POST /api/push/subscriptions
    js/offline.js          dernières données dans IndexedDB (mode hors connexion)
    js/format.js           libellés, couleurs des niveaux, heures Africa/Tunis
    js/icons.js            icônes Lucide (ISC) en SVG inline
    js/components/         carte Leaflet, courbes SVG, pastilles, modales, toasts
    js/demo.js             backend simulé (?demo=1 uniquement, jamais chargé sinon)
    js/components/bulletin.js  texte d'un bulletin en français ou en arabe (lang, dir)
    vendor/                Leaflet 1.9.4 (BSD-2), police Inter (OFL)
  frontoffice/             espace citoyen  : index.html, manifest, sw.js, css/citizen.css, js/ (app, vues)
  backoffice/              espace pilotage : index.html, manifest, sw.js, css/pilotage.css, js/ (app, coquille, vues)
  tests/                   tests `node --test` des règles du compte et de la fusion des préférences (non publiés)
```

Rendu : des fonctions JavaScript produisent le HTML (valeurs échappées par `esc()`), le routage se fait
par le hash (`#dashboard`, `#alerts`, `#station/<code>`…) et chaque vue s'abonne au store pour se mettre à
jour quand un message temps réel la concerne.

## Contrats utilisés

| Besoin | Appel |
|---|---|
| Connexion | `POST /api/auth/login` → `{token, user}` puis `GET /api/auth/me` |
| Stations | `GET /api/stations`, `GET/PUT/DELETE /api/stations/{code}` (`If-Match`), `POST /api/stations` |
| Mesures | `GET /api/stations/{code}/measurements?minutes=` ou `?from=&to=` |
| Commandes | `POST /api/stations/{code}/commands` (202, `PENDING`) puis messages WebSocket `command` |
| Mode | `PUT /api/stations/{code}/mode` `{mode: AUTO \| MANUAL}` |
| Alertes | `GET /api/alerts?active=&station=&limit=`, `POST /api/alerts/{id}/ack` |
| Indicateurs | `GET /api/kpi?days=` ou `?from=&to=` |
| Comptes | `GET/POST /api/users`, `PUT/DELETE /api/users/{id}` |
| Push | `GET /api/push/public-key`, `POST/DELETE /api/push/subscriptions` |
| Inscription | `POST /api/auth/register` `{fullName, username, email, password}` → 201 ; 400, 409, 429 |
| Préférences | `GET/PUT /api/me/preferences` `{favorites, radiusKm}` |
| Simulation | `POST /api/simulation/scenario` `{scenario}` → 202 `{scenario, stations: [codes]}` |
| Explication | `POST /api/assistant/explain` `{station}` → `{text, source: llm \| fallback, facts, generatedAt}` |
| Bulletins | `GET /api/bulletins` (publiés), `GET ?status=all`, `POST`, `PUT /{id}`, `POST /{id}/publish` |
| Temps réel | `wss://<hôte>/ws/live` (public) ou `?token=<jwt>` (opérateurs : + `alert`, `command`) |

Le front **n'invente ni ne recalcule** aucune règle métier : niveaux, prédiction, indice de risque, état
de la route (`roadOpen`) et automatismes viennent du serveur.

### Routes à fournir par le middleware

Les cinq dernières routes REST ci-dessus (inscription à bulletins) n'existent pas encore côté serveur. En attendant, le
front affiche « pas encore disponible sur ce serveur » sur une réponse 404 ou 405, et tout est utilisable avec `?demo=1`.
Points à respecter :

- **Inscription** : identifiant de 3 à 50 caractères `[A-Za-z0-9._-]`, mot de passe de 8 caractères minimum, rôle
  `CITIZEN` imposé par le serveur. Le message d'erreur contient `username`, `email` ou `password` : le front place alors
  l'erreur sous le bon champ (`username already exists`, `email already exists`, `invalid email`).
- **Profil** : `/auth/me` et `user` de `/auth/login` ajoutent `email` et `lastLoginAt`.
- **Préférences** : `radiusKm` vaut `null` si rien n'a été enregistré. `PUT` renvoie les préférences enregistrées et ignore
  les codes de stations inconnus au lieu de refuser la requête.
- **Simulation** : `scenario` vaut `calm`, `drizzle`, `storm`, `flash`, `fault` ou `season`. Le serveur ne vise que les
  stations dont le firmware commence par `sim-`, sans les passer en mode manuel.
- **Explication** : clés de `facts` affichées en clair : `alertLevel`, `levelCm`, `levelPct`, `slopeCmPerMin`, `rain`,
  `minutesToOverflow`, `barrier`, `alertReasons`. Réponse attendue en moins de 20 s.
- **Bulletins** : `{id, textFr, textAr, status: DRAFT | PUBLISHED, author, createdAt, publishedAt}`. `POST /bulletins` sans
  corps crée le brouillon ; `?status=all` est réservé à `OPERATOR` et `ADMIN` ; modifier un bulletin publié renvoie 409.

## Tests

```bash
cd frontend && node --test "tests/*.test.mjs"
```

## Lancer en local

### Pile complète (recommandé)

```bash
cd backend/deploy
cp .env.example .env               # puis changer les secrets
./scripts/gen-certs.sh floodwatch.local 127.0.0.1
docker compose up -d --build
sudo ./scripts/dns-hosts.sh floodwatch.local 127.0.0.1    # Windows : .\scripts\dns-hosts.ps1
```

- front-office : `https://www.floodwatch.local/` · back-office : `https://admin.floodwatch.local/`
  (comptes de `.env`)
- `frontend/frontoffice`, `frontend/backoffice` et `frontend/shared` sont montés en volume dans le
  conteneur WildFly (`/opt/jboss/wildfly/www/`) : une modification du front est visible au simple
  rechargement, sans rebuild (le Service Worker sert le réseau d'abord).

Générer des mesures avec le simulateur :

```bash
pip install -r backend/simulator/requirements.txt
python3 backend/simulator/floodwatch_sim.py --host localhost --port 8883 --tls --cafile backend/deploy/certs/ca.crt \
        --username gateway --password <MQTT_GATEWAY_PASSWORD> --scenario storm --speed 3 -v
```

| Scénario | Commande | Ce qu'on doit voir |
|---|---|---|
| Montée jusqu'au rouge | `--scenario storm --speed 3` | jaune → orange → rouge, barrière fermée, toast + bandeau rouge (back-office), bandeau « route fermée » (front-office), notification push |
| Averse soudaine | `--scenario flash` | montée rapide : vérifier le passage en orange puis rouge et la courbe en direct |
| Station muette | `--offline-after 60` | station grise « Hors ligne » puis alerte `OFFLINE` en 45 s au plus |
| Capteur défaillant | `--scenario fault` | badge « Capteur défaillant », alerte `SENSOR_FAULT` |

### Sans serveur (présentation)

```bash
cd frontend && python -m http.server 8080
```

Ouvrir `http://localhost:8080/frontoffice/?demo=1` et `http://localhost:8080/backoffice/?demo=1` : un
middleware simulé dans le navigateur reproduit les mêmes formats JSON (deux stations, orage toutes les 6 min).
Comptes : `operator` / `operator123!`, `admin` / `admin123!`. Sortir avec `?demo=0`.
Les comptes, préférences et bulletins créés en démonstration sont gardés en mémoire et disparaissent au rechargement.

## Mesurer la latence (objectif < 3 s mesure → affichage)

1. Ouvrir le back-office avec `?perf=1` (`https://admin.floodwatch.local/?perf=1`) et la console du navigateur.
2. Lancer le simulateur (`--scenario storm --speed 3`, période renforcée de 5 s).
3. Chaque mesure affiche `[perf] … ingestion → réception X ms, → affichage Y ms` ; toutes les 20 mesures,
   une synthèse donne la médiane, le 95e centile et le maximum.
4. Le trajet station → serveur (MQTT) s'ajoute : comparer l'heure d'envoi du simulateur (`-v`) avec
   `docker compose logs api`. Sur une même machine, les horloges sont identiques.

Pour les notifications (< 10 s) : abonner un appareil (menu du profil au back-office, Paramètres au front-office),
puis mesurer entre le passage au rouge (journal de l'API) et l'apparition de la notification.

## Hors connexion

- Le Service Worker met en cache l'enveloppe (HTML, CSS, JS, icônes, police, Leaflet) et une partie des
  tuiles OpenStreetMap. L'API étant sur une autre origine, ses réponses ne passent jamais par le cache.
- Les applications enregistrent les dernières données dans IndexedDB (stations, alertes et points des
  30 dernières minutes pour le back-office ; stations et dernier bulletin pour le front-office) et les réaffichent avec le bandeau
  « Données mémorisées » quand le serveur est injoignable.
- Commandes, changement de mode, acquittements et configuration sont désactivés hors connexion.
- Les données du back-office sont effacées à la déconnexion (poste potentiellement partagé).
- Test : DevTools → Application → Service Workers (actif), puis Network → Offline et recharger.

## Déploiement

Aucun build : sur la VM, `git pull` dans le dépôt suffit (WildFly sert `frontend/` en volume ; sur un
serveur hors Docker, synchroniser les trois dossiers vers `$WILDFLY_HOME/www/`).
Le Service Worker charge le réseau d'abord : la nouvelle version est servie dès le rechargement. Changer
`VERSION` dans `frontoffice/sw.js` et `backoffice/sw.js` force en plus le renouvellement du cache hors
ligne. Undertow sert les deux `sw.js` et les manifestes avec `Cache-Control: no-store` (filtre
`no-store` de `add-host.cli`), pour que la mise à jour soit immédiate.

## Écarts connus avec le middleware (contournements isolés dans le front)

| Écart | Contournement (marqué `TEMPORAIRE` ou `ÉCART API` dans le code) | Évolution proposée |
|---|---|---|
| L'ETag d'une station change à chaque mesure (`@Version`) | `backoffice/js/station-form.js` compare la configuration avant d'envoyer `If-Match` | ETag propre à la configuration |
| Commande expirée = `FAILED` + texte « délai d'acquittement dépassé » | `shared/js/format.js` `commandState()` reconnaît le texte | statut `EXPIRED` |
| Pas d'endpoint des épisodes de crue | `backoffice/js/views/history.js` les reconstitue depuis les alertes rouges | `GET /api/episodes` |
| Pas de commentaire d'acquittement | champ retiré de la modale | `POST /alerts/{id}/ack {comment}` |
| `GET /api/alerts` réservé aux opérateurs | le Citoyen déduit ses alertes de l'état public des stations | endpoint public des alertes en cours (facultatif) |
| Push citoyen : orange, rouge et fin du rouge, sans choix | écran Paramètres en lecture seule | champ `levels` dans l'abonnement (facultatif) |
| `rain` est une intensité 0..1 (la maquette parlait de mm/h) | affichée en % | à confirmer |
| Lien des notifications toujours `"/"` | les Service Workers ouvrent la fiche à partir du champ `station` | `url` selon l'audience |

## Conventions

En-tête de commentaire sur chaque fichier (module, couche, équipe, auteur, dates, version), un commentaire
JSDoc par fonction, interface en français, aucune dépendance npm.
