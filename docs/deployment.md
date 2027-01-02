# Déploiement

## 0. Hébergement public : VM Azure, sans Docker ni Nginx

En production, **aucun conteneur et aucun proxy** : chaque composant est un service `systemd` de la
VM, et **WildFly termine lui-même le TLS** (ports 80 et 443, `middleware/wildfly/add-tls.cli`).
Docker Compose ne sert plus qu'au développement local (§ 1).

| Service systemd | Rôle | Écoute |
|---|---|---|
| `floodwatch-wildfly` | API, IAM, WebSocket, les deux PWA, TLS | **80, 443** |
| `postgresql` | base de données | 127.0.0.1:5432 |
| `floodwatch-mqtt-cloud` | broker Cloud (comptes, ACL, TLS 1.3, AC privée) | **8883**, 127.0.0.1:1883 |
| `floodwatch-mqtt-local` | broker de la passerelle simulée | 127.0.0.1:1884 |
| `floodwatch-node-red` | passerelle fog | 127.0.0.1:1880 |
| `floodwatch-simulator` | stations simulées | — |
| `floodwatch-mlflow` / `floodwatch-trainer` | cycle MLOps | 127.0.0.1:5000 |

**Version du serveur.** WildFly n'est plus une image Docker : le module Maven `middleware/server`
télécharge la distribution officielle de Maven Central à la version `version.wildfly` du pom
parent (seule source de vérité), y dépose `api-1.0.war` et le pilote JDBC. Migrer vers un correctif
(42.0.0 → 42.0.2) revient à changer cette ligne — ce que Dependabot fait seul (`.github/dependabot.yml`).

**Dans les consoles (une fois) :**

1. `duckdns.org` : créer un nom, p. ex. `floodwatch-cot`, et garder le **jeton** (jamais dans le dépôt).
   DuckDNS fait pointer **tous les sous-noms** (`www.`, `admin.`, `api.`, `iam.`, `mqtt.`) vers la VM.
2. Portail Azure → *Machines virtuelles → Créer* : image **Ubuntu Server 26.04 LTS**, 2 vCPU et
   **4 Gio au moins** (`B2als_v2`, `B2as_v2`, `B2s`…), authentification par **clé SSH**, ports
   entrants **22, 80, 443** ; puis *Mise en réseau → Ajouter une règle de port d'entrée* : **TCP 8883** ;
   et *Adresse IP publique → Configuration* : **Statique**.

**Avec un nom de domaine à soi** (p. ex. `floodwatch-supcom.me`) : l'étape DuckDNS disparaît. Chez le bureau
d'enregistrement, supprimer les enregistrements de parking, puis créer :

| Type | Nom | Valeur |
|---|---|---|
| A | `@` | adresse IP publique de la VM |
| A | `*` | la même adresse (couvre `www`, `admin`, `api`, `iam` et `mqtt`) |
| CAA | `@` | `0 issue "letsencrypt.org"` |

Attendre que `nslookup www.floodwatch-supcom.me` renvoie l'adresse de la VM, puis lancer
`bash install.sh floodwatch-supcom.me vous@exemple.tn` : aucun jeton n'est demandé, le certificat et WildFly
utilisent ce nom. Il n'y a pas de mise à jour automatique de l'adresse : garder une IP **statique**. Le nom doit
être renouvelé avant son échéance. *Procédure déduite de `install.sh`, pas encore exécutée avec ce domaine.*

**Sur la VM** (`ssh -i <clé.pem> azureuser@<ip-publique>`) :

```bash
curl -fsSLO https://raw.githubusercontent.com/baderddine725/FloodWatch_cot/main/backend/deploy/azure/install.sh
bash install.sh floodwatch-cot.duckdns.org vous@exemple.tn      # le jeton DuckDNS est demandé
```

Le script (`backend/deploy/azure/install.sh`, rejouable) :

1. ajoute 2 Gio de swap et installe les paquets Ubuntu (Maven, PostgreSQL, Mosquitto, Python, certbot),
   puis **Java 25** et **Node.js 26.14.0 LTS** (`azure/runtimes.sh`, versions fixées et vérifiées) ;
2. crée le compte de service `floodwatch`, clone le dépôt dans `/opt/floodwatch/src` ;
3. génère les secrets dans `/etc/floodwatch/floodwatch.env` (root:floodwatch, 640), gardés d'une
   exécution à l'autre ; crée le rôle et la base PostgreSQL ;
4. crée l'AC privée du broker MQTT (`/etc/floodwatch/tls/ca.crt`, à copier sur les passerelles) ;
5. installe les environnements Python (simulateur, MLOps, MLflow) et Node-RED, puis les services ;
6. construit la version du middleware (`azure/build-release.sh` : Maven, WildFly, WAR, PWA) et
   l'installe (`azure/deploy-release.sh` : configuration jboss-cli pour le domaine, bascule
   atomique, contrôle de santé, **retour arrière automatique** en cas d'échec) ;
7. relie le nom DuckDNS à l'IP (puis toutes les 5 min) et obtient le certificat **Let's Encrypt**
   des cinq noms web ; WildFly sert le défi ACME sur le port 80. `certbot.timer` le renouvelle ;
   `azure/cert-hook.sh` le recharge dans WildFly **à chaud** (Elytron `key-store:load`) ;
8. active le pare-feu de la VM (22, 80, 443, 8883).

| Adresse | Contenu |
|---|---|
| `https://www.floodwatch-cot.duckdns.org/` | espace citoyen (PWA installable) |
| `https://admin.floodwatch-cot.duckdns.org/` | espace de pilotage (`sudo grep ^ADMIN_PASSWORD /etc/floodwatch/floodwatch.env`) |
| `https://api.floodwatch-cot.duckdns.org/api/health` | état de l'API |
| `mqtts://floodwatch-cot.duckdns.org:8883` | broker des passerelles réelles (AC privée) |

**Sécurité TLS (note SSL Labs) :**

| Point | Réglage | Où |
|---|---|---|
| Protocole | **TLS 1.3 uniquement** (TLS 1.2 refusé), comme le broker MQTT Cloud | `middleware/wildfly/add-tls.cli` |
| Suites | `TLS_AES_256_GCM_SHA384`, `TLS_CHACHA20_POLY1305_SHA256`, `TLS_AES_128_GCM_SHA256` : toutes AEAD et à confidentialité persistante ; plus aucune suite CBC « WEAK » | `add-tls.cli` |
| HSTS | `max-age=31536000; includeSubDomains; preload` | `middleware/wildfly/configure.cli` |
| Contrôle | le test de fumée du CD refuse une version qui accepte TLS 1.2 ou n'envoie pas cet en-tête | `azure/smoke-test.sh` |

Deux points ne se règlent **pas dans le code**, mais auprès du DNS et des navigateurs :

- **HSTS Preloading** : `duckdns.org` figure dans la *Public Suffix List*, donc
  `floodwatch-cot.duckdns.org` peut être inscrit. Une fois la version déployée, le propriétaire du nom
  le soumet sur <https://hstspreload.org> (vérification automatique de l'en-tête et de la redirection).
  L'inscription n'apparaît dans Chrome, Edge et Firefox qu'après leurs prochaines versions (quelques
  semaines à quelques mois). Elle est **difficile à retirer** : tous les sous-noms devront rester en HTTPS.
- **DNS CAA** : un enregistrement CAA dit quelles autorités ont le droit d'émettre un certificat pour
  le nom. DuckDNS ne permet de créer que des enregistrements A, AAAA et TXT : **pas de CAA possible sur
  un nom DuckDNS**. Il faut un nom de domaine à soi (ou une zone Azure DNS) et y ajouter :
  ```
  floodwatch.example.tn.  CAA  0 issue "letsencrypt.org"
  floodwatch.example.tn.  CAA  0 iodef "mailto:securite@example.tn"
  ```
  puis relancer `install.sh` avec ce nom à la place du nom DuckDNS.

**Exploitation :** `systemctl list-units 'floodwatch-*'`, `journalctl -u floodwatch-wildfly -f`,
journaux d'accès dans `/var/log/floodwatch/wildfly/`. MLflow et Node-RED par tunnel SSH :
`ssh -L 5000:127.0.0.1:5000 -L 1880:127.0.0.1:1880 azureuser@<ip>`.

**Essai local du script** (sans VM) : dans un conteneur Ubuntu 26.04 avec systemd,
`LOCAL_SRC=<copie du dépôt> PUBLIC=0 bash install.sh <nom> <courriel>` installe tout sauf DuckDNS,
Let's Encrypt et le pare-feu.

## 0 bis. Déploiement continu et migration automatique des correctifs

```
 Dependabot (quotidien)          git push sur main
   │ PR « WildFly 42.0.0 -> 42.0.1 »   │
   ▼                                   │
 middleware.yml : tests JUnit, WildFly provisionné depuis Maven Central,
                  version DÉMARRÉE et interrogée en HTTPS (smoke-test.sh)
   │ vert + correctif (semver patch)   │
   ▼                                   ▼
 dependabot-automerge.yml : fusion ──► deploy.yml : reconstruit, re-teste, envoie par SSH,
                                       update-services.sh puis deploy-release.sh
                                       (bascule, contrôle de santé, retour arrière auto)
```

| Fichier | Rôle |
|---|---|
| `.github/dependabot.yml` | veille Maven (dont **WildFly** : `version.wildfly`), pip, npm (Node-RED), Docker, Actions ; majeures ignorées |
| `.github/workflows/middleware.yml` | CI du middleware **et de son serveur** : un correctif de WildFly qui ne démarre pas, ne déploie pas le WAR ou casse le TLS est refusé |
| `.github/workflows/dependabot-automerge.yml` | correctif seulement : attend **tous** les contrôles, fusionne, lance `deploy.yml` |
| `.github/workflows/deploy.yml` | CD vers la VM, à chaque modification de `main` |
| `backend/deploy/azure/smoke-test.sh` | démarre une version comme sur la VM et vérifie HTTPS, hôtes virtuels, HSTS, repli SPA |
| `backend/deploy/azure/update-services.sh` | dépôt de la VM au commit déployé ; ne redémarre que les services modifiés |

Une version **mineure** (42.0 → 42.1) est testée de la même façon mais fusionnée par un humain ;
une **majeure** (42 → 43) se migre à la main : changer `version.wildfly`, la CI dit si cela démarre.

**Mise en service (une fois) :** sur la VM, `sudo bash /opt/floodwatch/src/backend/deploy/azure/setup-cd.sh`
crée le compte `deploy` (clé SSH dédiée, `sudo` limité à `update-services.sh` et `deploy-release.sh`)
et affiche les trois secrets à créer dans GitHub (*Settings → Secrets and variables → Actions*) :
`AZURE_VM_HOST`, `AZURE_VM_SSH_KEY`, `AZURE_VM_KNOWN_HOSTS`. Déploiement manuel :
*Actions → Déploiement Azure → Run workflow*.

## 1. Développement local (Docker Compose)

Prérequis : ports 80, 443, 8883 ouverts et 53 (UDP/TCP) si la VM doit servir le DNS du domaine.

Depuis la version 2.0, **WildFly 42 sert aussi les deux front-ends** (hôtes virtuels Undertow) et le
déploiement expose quatre noms DNS d'un même domaine : `www.`, `admin.`, `api.`, `iam.` (plus
`mqtt.` pour le broker). Depuis la version 3.0, **plus de Nginx** : WildFly écoute lui-même sur 80
(redirection vers HTTPS) et 443 (certificat de l'AC privée, `certs/server.p12`), et l'en-tête `Host`
choisit l'hôte virtuel. Le conteneur `api` est construit à partir du même serveur provisionné par
Maven que la VM Azure.

```bash
curl -fsSL https://raw.githubusercontent.com/baderddine725/FloodWatch_cot/main/backend/deploy/scripts/install-vm.sh \
  | bash -s -- https://github.com/baderddine725/FloodWatch_cot.git floodwatch.example.tn
```

Le script installe Docker, clone le dépôt et génère `backend/deploy/.env` (secrets aléatoires, `BASE_DOMAIN`,
`PUBLIC_IP`) ainsi que les certificats (SAN joker `*.<domaine>`). Il lance ensuite
`docker compose up -d --build`.

> `BASE_DOMAIN` est lu **à la construction de l'image** : les alias des hôtes virtuels sont écrits
> dans `standalone.xml` par `middleware/wildfly/configure.sh`. Changer de domaine impose donc un
> `docker compose build` (et non un simple `restart`).

### Résolution du domaine local

Le service `dns` (CoreDNS, `backend/deploy/coredns/Corefile`) fait pointer **tout** nom du domaine vers
`PUBLIC_IP` et transmet le reste aux résolveurs publics. Trois façons de l'utiliser :

1. **Résolveur du poste client** → l'adresse de la VM. Sous Ubuntu, le port 53 est déjà occupé par
   `systemd-resolved` : ajouter `DNSStubListener=no` dans `/etc/systemd/resolved.conf` puis
   `sudo systemctl restart systemd-resolved`, ou choisir un autre `DNS_PORT` dans `.env`.
2. **Fichier hosts** (le plus simple sur un poste de travail, et obligatoire en pratique avec un
   domaine en `.local`, réservé au mDNS par la RFC 6762) :
   ```bash
   sudo ./scripts/dns-hosts.sh floodwatch.local 127.0.0.1      # Linux / macOS
   ```
   ```powershell
   .\scripts\dns-hosts.ps1 -Domain floodwatch.local -Ip 127.0.0.1   # PowerShell administrateur
   ```
3. **DNS de l'infrastructure** : créer un enregistrement joker `*.<domaine>` vers la VM.

Mise à jour (déploiement exclusivement depuis GitHub) : `backend/deploy/scripts/update.sh` (`git pull` + reconstruction).

### Certificat reconnu par les smartphones

Les PWA (installation, Service Worker, Web Push) exigent un HTTPS de confiance : c'est le rôle du
déploiement public (§ 0, Let's Encrypt). En local, importer `backend/deploy/certs/ca.crt` dans le
magasin de confiance du poste suffit au navigateur.

### Vérifications

```bash
D=floodwatch.local
curl -k https://api.$D/api/health      # {"status":"UP","database":true,"mqtt":true,...}
curl -k -o /dev/null -w '%{http_code}\n' https://www.$D/          # 200 : front-office
curl -k -o /dev/null -w '%{http_code}\n' https://admin.$D/        # 200 : back-office
curl -k -o /dev/null -w '%{http_code}\n' https://www.$D/shared/css/base.css   # 200 : code commun
curl -k -o /dev/null -w '%{http_code}\n' https://iam.$D/api/stations          # 404 : hors périmètre IAM
docker compose logs -f api             # « MQTT connected », « Subscribed to ... »
```

Contrôle du routage sans DNS (en-tête `Host` forcé) :

```bash
curl -s -o /dev/null -w '%{http_code}\n' -H "Host: admin.floodwatch.local" http://localhost:8080/
```

## 2. Passerelle Raspberry Pi

```bash
git clone https://github.com/baderddine725/FloodWatch_cot.git && cd FloodWatch_cot/backend/gateway
sudo ./install-gateway.sh mqtt.floodwatch.example.tn gw-ariana-01 <MQTT_GATEWAY_PASSWORD> ../deploy/certs/ca.crt
sudo mosquitto_passwd /etc/mosquitto/floodwatch.passwd underpass-01   # un compte par station
sudo systemctl restart mosquitto
```

Configurer le Raspberry Pi en point d'accès Wi-Fi WPA2 (ou utiliser le Wi-Fi existant) pour les stations.
L'éditeur Node-RED est accessible sur `http://<ip-passerelle>:1880`.

## 3. Stations ESP32

1. Câblage : HC-SR04 TRIG→GPIO5, ECHO→GPIO18 (**pont diviseur 1 kΩ/2 kΩ**), pluie AO→GPIO34,
   servo→GPIO13, LED rouge/orange/verte→GPIO25/26/27, buzzer→GPIO14 (via transistor).
2. `cp firmware/include/station_config.example.h firmware/include/station_config.h` : renseigner le code de station,
   le Wi-Fi, l'IP de la passerelle et le mot de passe MQTT.
3. `cd firmware && pio run -t upload && pio device monitor`.
4. Créer la station dans le back-office (`https://admin.<domaine>/`, même code). Ses seuils sont envoyés automatiquement (topic `config` retenu).

## 4. Développement local sans Docker

PostgreSQL et Mosquitto locaux, puis WildFly 42 :

```bash
cd middleware && mvn package
cp /chemin/postgresql.jar /tmp/postgresql.jar
JBOSS_HOME=$WILDFLY_HOME BASE_DOMAIN=floodwatch.local ./wildfly/configure.sh
cp api/target/api-1.0.war $WILDFLY_HOME/standalone/deployments/
ln -s "$PWD/../frontend/frontoffice" $WILDFLY_HOME/www/frontoffice   # ou copier les dossiers
ln -s "$PWD/../frontend/backoffice"  $WILDFLY_HOME/www/backoffice
ln -s "$PWD/../frontend/shared"      $WILDFLY_HOME/www/shared
DB_HOST=localhost DB_PASSWORD=... MQTT_BROKER_URL=tcp://localhost:1883 JWT_SECRET=... \
  $WILDFLY_HOME/bin/standalone.sh
```

`configure.sh` enchaîne `configure.cli` (source de données, filtres Undertow), puis `add-api.cli` et
`add-host.cli`. Sur un serveur **déjà démarré**, les mêmes scripts s'appliquent un par un — c'est le
mode prévu pour une chaîne d'intégration continue :

```bash
jboss-cli.sh --connect --file=wildfly/add-api.cli  --properties=wildfly/hosts/api.properties
jboss-cli.sh --connect --file=wildfly/add-host.cli --properties=wildfly/hosts/www.properties
jboss-cli.sh --connect --file=wildfly/add-host.cli --properties=wildfly/hosts/admin.properties
```

API : `http://localhost:8080/api` (alias `localhost` de `api-host`). Les front-ends ne répondent
que sur leurs noms DNS : ajoutez-les au fichier hosts, ou forcez l'en-tête `Host` avec `curl`.

## Variables d'environnement de l'API

| Variable | Défaut | Rôle |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` | postgres, 5432, floodwatch | source de données |
| `MQTT_BROKER_URL` | `tcp://localhost:1883` | `ssl://hôte:8883` pour TLS |
| `MQTT_BROKER_USERNAME`, `MQTT_BROKER_PASSWORD` | – | compte du middleware |
| `MQTT_BROKER_TRUSTSTORE_PATH`, `…_PASSWORD` | – | CA privée (.jks ou .p12) |
| `JWT_SECRET` (≥ 32 car.), `JWT_TTL_SECONDS` | aléatoire, 28800 | jetons |
| `ADMIN_USERNAME/PASSWORD`, `OPERATOR_USERNAME/PASSWORD` | admin / operator | comptes créés au 1er démarrage |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | générées | Web Push |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | –, `gemini-3.5-flash-lite` | assistant « Expliquer la situation » ; sans clé, texte automatique |
| `ASSISTANT_MAX_PER_HOUR` | 30 | appels à l'IA par utilisateur et par heure |
| `STATION_OFFLINE_AFTER_SECONDS`, `COMMAND_ACK_TIMEOUT_SECONDS` | 45, 15 | supervision |
| `SEED_DEMO_STATIONS` | true | crée les 2 stations de la maquette |

### Clé de l'assistant (Gemini)

1. Créer une clé sur <https://aistudio.google.com/apikey>. Offre gratuite : Google peut réutiliser les textes envoyés ;
   l'API n'envoie que des mesures de station, sans nom, compte ni position.
2. Sur la VM : `sudo nano /etc/floodwatch/floodwatch.env`, ajouter `GEMINI_API_KEY=<clé>`, puis
   `sudo systemctl restart floodwatch-wildfly`. En local : `backend/deploy/.env` (ignoré par Git).
3. Vérifier : *Expliquer la situation* affiche « Texte généré par IA ». Sinon, la raison est enregistrée :
   `sudo -u postgres psql floodwatch -c "select created_at, source, reason from assistant_logs order by 1 desc limit 5"`.

La clé ne doit jamais être mise dans Git, dans le front-end ou dans un message. Si elle a fuité : la supprimer et en créer une autre.
