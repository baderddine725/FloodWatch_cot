<!--
  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
  Couche    : firmware – back-end & IoT
  Fichier   : firmware/README.md
  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
  Auteur    : Ksontini Amine
  Créé le   : 2026-11-05          Modifié le : 2027-01-02
  Version   : 1.1
-->

# Firmware de la station FloodWatch (ESP32)

Firmware PlatformIO / Arduino ([`src/main.cpp`](src/main.cpp)). Il fait le même travail qu'une station
simulée : mesure du niveau (HC-SR04) et de la pluie, barrière (servo), feu (3 LED), sirène (buzzer),
Last Will MQTT, règle de sécurité locale à 85 % et Thing Description WoT publiée à la connexion.

## 1. Matériel et câblage (ESP32 DevKit v1)

| Composant | Broche ESP32 | Remarque |
|---|---|---|
| HC-SR04 `TRIG` | GPIO 5 | |
| HC-SR04 `ECHO` | GPIO 18 | **pont diviseur 1 kΩ / 2 kΩ** : l'écho sort en 5 V, l'ESP32 accepte 3,3 V |
| HC-SR04 `VCC` / `GND` | 5 V (VIN) / GND | |
| Capteur de pluie `AO` | GPIO 34 | entrée analogique (ADC1, compatible Wi-Fi) |
| Servo SG90 (signal) | GPIO 13 | alimentation 5 V, masse commune avec l'ESP32 |
| LED rouge / orange / verte | GPIO 25 / 26 / 27 | résistance 220 Ω en série |
| Buzzer actif | GPIO 14 | via transistor NPN (le buzzer tire trop de courant pour une broche) |
| LED d'état | GPIO 2 (intégrée) | fixe = MQTT connecté, clignote = déconnecté |

Brochage et étalonnage modifiables dans `include/station_config.h`.

## 2. Configuration

```powershell
cd firmware
Copy-Item include\station_config.example.h include\station_config.h   # ignoré par git (secrets)
```

À renseigner dans `station_config.h` :

| Constante | Valeur pour un essai sur la pile Docker du PC |
|---|---|
| `STATION_CODE` | `underpass-01` (doit figurer dans `STATION_CODES` de `backend/deploy/.env`) |
| `MQTT_PASSWORD` | valeur de `STATION_PASSWORD` dans `backend/deploy/.env` |
| `WIFI_SSID`, `WIFI_PASSWORD` | ton réseau Wi-Fi (le même que le PC) |
| `MQTT_HOST` | adresse IP du PC (`ipconfig`), `MQTT_PORT` = 1883 (broker `mosquitto-local`) |
| `USE_GATEWAY_RAW` | `1` (mesures brutes filtrées par Node-RED) |
| `USE_TLS` | `0` (le TLS 1.3 est entre la passerelle et le Cloud) |
| `STATION_TYPE`, `STATION_TITLE`, `STATION_ZONE`, `STATION_LAT`, `STATION_LON` | identité publiée dans la TD |

Sous Windows, autoriser le port 1883 en entrée dans le pare-feu (réseau privé).

## 3. Compiler et flasher

- **Compilation seule**, sans rien installer : `cd backend/deploy; docker compose --profile tools run --rm firmware`.
- **Flashage** : il faut l'accès au port USB, donc PlatformIO sur le PC (extension *PlatformIO IDE* de
  VS Code, ou `pip install platformio`) :

```powershell
cd firmware
pio run -t upload        # compile et flashe
pio device monitor       # moniteur série, 115200 bauds
```

Messages attendus au démarrage :

```
FloodWatch station underpass-01 – firmware 1.1.0
[WIFI] connexion...
[MQTT] connexion...
[WOT] Thing Description publiée (8xxx octets)
[MQTT] connecté
[CONFIG] critique 20.0 cm, rouge 85 %
```

## 4. Procédure de test sur la vraie carte

Pile Docker démarrée (`docker compose --profile iot up -d`, simulateur arrêté pour ne pas mélanger :
`docker compose stop simulator`), MQTT Explorer connecté à `localhost:1883` avec le compte `diag`.

Avec les réglages par défaut, le capteur est supposé **à 30 cm du fond** (`sensorHeightCm`) et le niveau
critique vaut **20 cm** : niveau = 30 − distance mesurée. Rapprocher la main du capteur revient donc à
faire monter l'eau.

| # | Action | Résultat attendu | OK |
|---|---|---|---|
| 1 | Mise sous tension | LED d'état fixe ; `floodwatch/stations/underpass-01/status` = `online` (retenu) | ☐ |
| 2 | Lire `…/td` dans MQTT Explorer | TD complète, `id` = `urn:floodwatch:station:underpass-01`, `location` correcte | ☐ |
| 3 | Rien devant le capteur (≈ 30 cm) | `fw/raw/underpass-01/telemetry` toutes les 30 s, niveau ≈ 0 ; feu vert | ☐ |
| 4 | Mouiller le capteur de pluie | `rain` > 0,2 ; mesures toutes les 5 s (`sampling` = `WATCH`) | ☐ |
| 5 | Main à **20 cm** (niveau 10 cm = 50 %), puis à **17 cm** (niveau 13 cm = 65 %) | jaune puis orange côté PWA Pilotage ; pas de fermeture | ☐ |
| 6 | Main à **moins de 13 cm** (niveau > 17 cm = 85 %) | **sans attendre le Cloud** : servo fermé, LED rouge, buzzer ; série `[SECURITE] … fermeture autonome` ; `state.localSafety` = `true` | ☐ |
| 7 | Depuis la PWA Pilotage, ouvrir la barrière (main toujours proche) | refus : `ack.ok` = `false`, « verrouillage sécurité » | ☐ |
| 8 | Retirer la main (> 18 cm, sous 60 %) | réouverture **après 60 s** : `[SECURITE] retour sous le seuil orange` | ☐ |
| 9 | Commandes manuelles (feu, sirène) depuis la PWA | exécutées, `[CMD] light=ORANGE -> OK`, acquittement `ok=true` | ☐ |
| 10 | Débrancher le Wi-Fi (couper le point d'accès) puis refaire l'étape 6 | la barrière se ferme quand même (règle locale) ; LED d'état clignote | ☐ |
| 11 | Débrancher l'alimentation de l'ESP32 | `status` = `offline` publié par le broker (Last Will), puis alerte « hors ligne » | ☐ |
| 12 | Obstacle hors de portée / capteur débranché | `sensorOk` = `false` ; alerte « capteur défaillant » côté middleware | ☐ |

Si l'étape 1 échoue, le moniteur série affiche le code d'erreur MQTT (`[MQTT] échec rc=…`) :
`rc=5` = mot de passe ou compte refusé (vérifier `STATION_CODE` / `STATION_PASSWORD`),
`rc=-2` = broker injoignable (IP du PC, pare-feu, port 1883).

## 5. Station virtuelle (Wokwi)

[Wokwi](https://wokwi.com) simule la carte ESP32 et ses composants à l'écran. Il exécute **le même
programme** que la vraie carte ; seule la configuration réseau change
([`station_config.wokwi.h`](include/station_config.wokwi.h)). Montage : [`diagram.json`](diagram.json),
mêmes broches qu'à la section 1 (vérifié par `backend/simulator/tests/test_wokwi.py`).

### 5.1 Installation (une seule fois)

1. Dans VS Code, installer l'extension **Wokwi** (`wokwi.wokwi-vscode`).
2. `F1` → **Wokwi: Request a new License** : créer un compte gratuit et confirmer dans le navigateur.

### 5.2 Lancer

1. Ouvrir le dossier `firmware/` dans VS Code (**Fichier → Ouvrir le dossier**) : Wokwi y cherche `wokwi.toml`.
2. Obtenir le programme, au choix :
   - **le télécharger** : GitHub → *Actions* → *Back-end & IoT* → dernière exécution → `station-wokwi`, puis
     copier `firmware.bin` et `firmware.elf` dans `firmware/.pio/build/wokwi/` ;
   - **le compiler** avec l'extension PlatformIO IDE : `pio run -e wokwi` (environ 6 Go d'outils à la première
     compilation).
3. `F1` → **Wokwi: Start Simulator**.

### 5.3 Démonstration : l'eau monte, la barrière se ferme

Le capteur est à 30 cm du fond : plus la distance est petite, plus l'eau est haute. Il pleut un peu au
départ, donc la station mesure toutes les 5 s. Chaque mesure s'affiche dans le moniteur série.

| # | Action | Résultat attendu |
|---|---|---|
| 1 | Démarrer | `[MESURE] … barriere OPEN, feu GREEN` ; LED verte |
| 2 | Cliquer sur le HC-SR04 et régler la distance à **10 cm** (100 %) | en 5 s environ : `[SECURITE] NORMAL -> LOCAL_SAFETY`, le servo tourne, LED rouge, buzzer |
| 3 | Remettre **30 cm** | la barrière reste fermée, puis se rouvre **après 60 s** : `LOCAL_SAFETY -> NORMAL` |
| 4 | Régler **100 cm** (hors de portée) | `capteur aveugle`, LED orange ; après **120 s** sous la pluie, fermeture de précaution sans buzzer (`DEGRADED`) |

La fermeture se fait à 13 cm ou moins (85 %). Entre 30 et 85 %, le feu reste vert : le jaune et l'orange sont
décidés par le Cloud, absent ici. La LED bleue de la carte clignote, car la station n'a pas de broker : la
règle de sécurité fonctionne sans lui.

Différences avec la vraie carte : la pluie est un curseur (à droite = sec, à gauche = forte pluie) ; le
buzzer de Wokwi attend une note, il fait donc de simples clics ; l'écho n'a pas besoin du pont diviseur.

### 5.4 Test automatique

[`test/wokwi/barriere.test.yaml`](test/wokwi/barriere.test.yaml) rejoue les étapes 1 à 3. Il faut
[wokwi-cli](https://docs.wokwi.com/wokwi-ci/cli-installation) et un jeton gratuit
(<https://wokwi.com/dashboard/ci>, 50 minutes de simulation par mois) dans la variable `WOKWI_CLI_TOKEN`.
**Ne jamais mettre ce jeton dans Git.** Le binaire est envoyé aux serveurs de Wokwi.

```powershell
cd firmware
wokwi-cli lint          # vérifie le montage, sans jeton
wokwi-cli . --scenario test/wokwi/barriere.test.yaml --timeout 150000
```

### 5.5 Liaison avec un broker (à tester)

Cette partie n'a **pas encore été essayée**. Créer `include/station_config.wokwi.local.h` (ignoré par git) :

```cpp
#undef MQTT_HOST
#undef MQTT_PASSWORD
#define MQTT_HOST     "host.wokwi.internal"   // le PC, vu depuis la carte virtuelle
#define MQTT_PASSWORD "valeur de STATION_PASSWORD dans backend/deploy/.env"
```

Puis démarrer la pile Docker sans le simulateur (section 4) et compiler sur le PC (le programme de GitHub n'a pas
ce fichier). Points à vérifier :

- l'accès au PC passe par la passerelle privée de Wokwi, livrée avec l'extension VS Code mais réservée aux
  comptes payants selon leur documentation ;
- la passerelle publique est surveillée par Wokwi et n'atteint pas le PC : ne pas y envoyer de vrai mot de passe ;
- le broker Cloud impose TLS 1.3 et un certificat privé (`USE_TLS`, `CLOUD_CA_PEM`).
