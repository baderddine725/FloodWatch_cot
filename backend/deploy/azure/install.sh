#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/install.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.1 – 2026-12-07   (Ubuntu 26.04 LTS, Java 25, Node.js 26.14.0 : runtimes.sh)
#  Rôle     : installation PUBLIQUE complète sur une VM Azure Ubuntu 26.04 LTS, SANS DOCKER :
#             chaque composant est un service systemd natif.
#
#               floodwatch-wildfly      WildFly (Maven Central) : API, PWA, TLS sur 80/443
#               postgresql              base de données (paquet Ubuntu)
#               floodwatch-mqtt-cloud   Mosquitto, TLS 1.3 sur 8883 (AC privée)
#               floodwatch-mqtt-local   Mosquitto de la passerelle, 127.0.0.1:1884
#               floodwatch-node-red     passerelle fog
#               floodwatch-simulator    stations simulées
#               floodwatch-mlflow       suivi MLOps, 127.0.0.1:5000
#               floodwatch-trainer      cycle MLOps
#
#             Étapes : swap ; paquets ; compte « floodwatch » ; dépôt + Java 25 / Node.js 26 ; secrets ; PostgreSQL ;
#             AC privée MQTT ; environnements Python et Node-RED ; services ; WildFly (version
#             construite ici, puis deploy-release.sh) ; DuckDNS ; Let's Encrypt ; pare-feu.
#             Rejouable : chaque étape garde ce qui existe (secrets, certificats, données).
#
#  Usage    : bash install.sh <nom>.duckdns.org <courriel-lets-encrypt>
#             (le jeton DuckDNS est demandé au clavier, puis gardé dans /etc/floodwatch, mode 600)
#  Variables: REPO (dépôt git), BRANCH (main)
#             Essai local (conteneur systemd, sans IP publique) : LOCAL_SRC=<dossier> PUBLIC=0
#             -> copie du dossier au lieu du clone ; ni DuckDNS, ni Let's Encrypt, ni pare-feu.
#  Portail Azure : ouvrir AUSSI les ports 80, 443 et 8883 dans le groupe de sécurité réseau.
# =============================================================================
set -euo pipefail
DOMAIN=${1:?usage: install.sh <nom>.duckdns.org <courriel>}
EMAIL=${2:?usage: install.sh <nom>.duckdns.org <courriel>}
REPO=${REPO:-https://github.com/baderddine725/FloodWatch_cot.git}
BRANCH=${BRANCH:-main}
SRC=/opt/floodwatch/src
ETC=/etc/floodwatch
ENV_FILE=$ETC/floodwatch.env
VAR=/var/lib/floodwatch
step() { printf '\n\033[1m== %s\033[0m\n' "$*"; }
[ "$(id -u)" = 0 ] || exec sudo -E bash "$0" "$@"
export DEBIAN_FRONTEND=noninteractive

# ------------------------------------------------------------------ 1. mémoire
step "1/12 Swap de 2 Gio (VM de 4 Gio : WildFly + PostgreSQL + MLOps)"
if ! swapon --show | grep -q .; then
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# ------------------------------------------------------------------ 2. paquets
step "2/12 Paquets Ubuntu (Maven, PostgreSQL, Mosquitto, Python, certbot)"
. /etc/os-release
[ "$VERSION_ID" = "26.04" ] || echo ">> attention : Ubuntu $VERSION_ID détecté, version cible 26.04 LTS" >&2
apt-get update -q
# Java 25 et Node.js 26.14.0 sont installés à l'étape 4 par runtimes.sh (versions du projet)
apt-get install -y -q maven postgresql mosquitto mosquitto-clients \
  python3-venv python3-pip certbot git curl openssl xz-utils ufw cron >/dev/null
# Le service Mosquitto du paquet est remplacé par nos deux brokers
systemctl disable --now mosquitto >/dev/null 2>&1 || true

# ------------------------------------------------------------------ 3. compte et dossiers
step "3/12 Compte de service « floodwatch » et dossiers"
id floodwatch >/dev/null 2>&1 || useradd --system --home-dir "$VAR" --shell /usr/sbin/nologin floodwatch
install -d -o floodwatch -g floodwatch "$VAR" "$VAR/node-red" "$VAR/ml" "$VAR/mlflow" /var/log/floodwatch/wildfly
install -d -m 755 "$VAR/acme/.well-known/acme-challenge" /opt/floodwatch/releases /opt/floodwatch/bin /opt/jboss
install -d -o mosquitto -g mosquitto "$VAR/mqtt-cloud" "$VAR/mqtt-local"
# 755 : Mosquitto (utilisateur mosquitto) doit traverser jusqu'à ses certificats ; les fichiers
# sensibles gardent leurs propres droits (floodwatch.env 640, web.p12 600, mqtt.key 640, jeton 600).
install -d -m 755 "$ETC" "$ETC/tls"

# ------------------------------------------------------------------ 4. dépôt
step "4/12 Dépôt ${LOCAL_SRC:-$REPO ($BRANCH)}"
if [ -n "${LOCAL_SRC:-}" ]; then
  # Essai hors ligne (conteneur systemd) : copie d'un dossier au lieu du clone
  rm -rf "$SRC" && mkdir -p "$SRC" && cp -a "$LOCAL_SRC"/. "$SRC"/
elif [ -d "$SRC/.git" ]; then
  git -C "$SRC" fetch -q origin "$BRANCH" && git -C "$SRC" checkout -q "$BRANCH" && git -C "$SRC" reset -q --hard "origin/$BRANCH"
else
  git clone -q --branch "$BRANCH" "$REPO" "$SRC"
fi
install -m 755 "$SRC/backend/deploy/azure/deploy-release.sh" "$SRC/backend/deploy/azure/cert-hook.sh" \
  "$SRC/backend/deploy/azure/update-services.sh" /opt/floodwatch/bin/
# Java 25 (WildFly, Maven) et Node.js 26.14.0 (Node-RED), aux versions fixées dans runtimes.sh
bash "$SRC/backend/deploy/azure/runtimes.sh"

# ------------------------------------------------------------------ 5. configuration et secrets
step "5/12 Configuration $ENV_FILE (secrets aléatoires, gardés d'une exécution à l'autre)"
touch "$ENV_FILE" && chown root:floodwatch "$ENV_FILE" && chmod 640 "$ENV_FILE"
get() { sed -n "s/^$1=//p" "$ENV_FILE" | tail -1; }
# (pas de « sed s|…| » : certaines valeurs contiennent « | », ex. GATEWAY_ACCOUNTS)
put() { sed -i "/^$1=/d" "$ENV_FILE"; printf '%s=%s\n' "$1" "$2" >> "$ENV_FILE"; }
secret() { [ -n "$(get "$1")" ] || put "$1" "$(openssl rand -hex "${2:-16}")"; }
for k in DB_PASSWORD MQTT_API_PASSWORD MQTT_GATEWAY_PASSWORD MQTT_OBSERVER_PASSWORD ADMIN_PASSWORD OPERATOR_PASSWORD \
         LOCAL_GATEWAY_PASSWORD LOCAL_DIAG_PASSWORD STATION_PASSWORD GATEWAY_CLOUD_PASSWORD NODE_RED_ADMIN_PASSWORD \
         TLS_KEYSTORE_PASSWORD; do secret "$k"; done
secret JWT_SECRET 32
GW=gw-ariana-01
STATIONS="upstream-01 wadi-01 underpass-01"
# Domaine et WildFly
put BASE_DOMAIN "$DOMAIN"
put TLS_KEYSTORE "$ETC/tls/web.p12"
put DB_HOST 127.0.0.1; put DB_PORT 5432; put DB_NAME floodwatch; put DB_USER floodwatch
put MQTT_BROKER_URL tcp://127.0.0.1:1883
put MQTT_BROKER_USERNAME floodwatch-api
put MQTT_BROKER_PASSWORD "$(get MQTT_API_PASSWORD)"
put MQTT_PUBLIC_URL "mqtts://mqtt.$DOMAIN:8883"
put ADMIN_USERNAME admin; put OPERATOR_USERNAME operator
put CORS_ALLOWED_ORIGINS ""
[ -n "$(get FORECAST_WEATHER_PROVIDER)" ] || put FORECAST_WEATHER_PROVIDER none
put ML_MODELS_DIR "$VAR/ml/models"
# Broker Cloud : comptes et passerelle dédiée (deploy/mosquitto/entrypoint.sh)
put MQTT_API_USERNAME floodwatch-api; put MQTT_GATEWAY_USERNAME gateway
put GATEWAY_ACCOUNTS "\"$GW|$(get GATEWAY_CLOUD_PASSWORD)|$STATIONS\""
# Broker local, passerelle Node-RED et stations simulées
put STATION_CODES "\"$STATIONS\""
put GATEWAY_ID "$GW"
put LOCAL_MQTT_HOST 127.0.0.1; put LOCAL_MQTT_PORT 1884; put LOCAL_MQTT_USER gateway
put LOCAL_MQTT_PASSWORD "$(get LOCAL_GATEWAY_PASSWORD)"
put CLOUD_MQTT_HOST localhost; put CLOUD_MQTT_PORT 8883; put CLOUD_MQTT_USER "$GW"
put CLOUD_MQTT_PASSWORD "$(get GATEWAY_CLOUD_PASSWORD)"
put CLOUD_CA_FILE "$ETC/tls/ca.crt"
put SIM_HOST 127.0.0.1; put SIM_PORT 1884; put SIM_USERNAME "{code}"
put SIM_PASSWORD "$(get STATION_PASSWORD)"
put SIM_RAW true; put SIM_STATIONS upstream-01,wadi-01,underpass-01
[ -n "$(get SIM_SCENARIO)" ] || put SIM_SCENARIO season
put SIM_TD_BROKER_URL "mqtts://mqtt.$DOMAIN:8883"
put SIM_STATIONS_FILE "$SRC/backend/gateway/stations.json"
# Cycle MLOps ; le réapprentissage hebdomadaire sur données réelles (2 h de CPU) est coupé par défaut
put ML_HOME "$VAR/ml"
put MLFLOW_TRACKING_URI http://127.0.0.1:5000
[ -n "$(get ML_RIVER_RETRAIN_DAYS)" ] || put ML_RIVER_RETRAIN_DAYS 0

# ------------------------------------------------------------------ 6. PostgreSQL
step "6/12 PostgreSQL : rôle et base « floodwatch »"
systemctl enable --now postgresql >/dev/null
sudo -u postgres psql -q -v pw="$(get DB_PASSWORD)" <<'SQL'
SELECT 'CREATE ROLE floodwatch LOGIN' WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'floodwatch')\gexec
ALTER ROLE floodwatch WITH LOGIN PASSWORD :'pw';
SELECT 'CREATE DATABASE floodwatch OWNER floodwatch' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'floodwatch')\gexec
SQL

# ------------------------------------------------------------------ 7. AC privée (MQTT) et certificat provisoire
step "7/12 AC privée FloodWatch (MQTT 8883) et certificat web provisoire"
PUBLIC_IP=$(curl -fsS --max-time 10 https://api.ipify.org || hostname -I | awk '{print $1}')
if [ ! -s "$ETC/tls/mqtt.crt" ]; then
  TLS_KEYSTORE_PASSWORD=$(get TLS_KEYSTORE_PASSWORD) bash "$SRC/backend/deploy/scripts/gen-certs.sh" "$DOMAIN" "$PUBLIC_IP"
  C=$SRC/backend/deploy/certs
  chmod 600 "$C/ca.key" "$C/server.key" "$C/server.p12"
  install -m 644 "$C/ca.crt" "$ETC/tls/ca.crt"
  install -m 644 "$C/server.crt" "$ETC/tls/mqtt.crt"
  install -m 640 -o root -g mosquitto "$C/server.key" "$ETC/tls/mqtt.key"
  # Le navigateur refusera ce certificat : il ne sert qu'à démarrer avant Let's Encrypt (étape 11)
  [ -s "$ETC/tls/web.p12" ] || install -m 600 -o floodwatch -g floodwatch "$C/server.p12" "$ETC/tls/web.p12"
fi

# ------------------------------------------------------------------ 8. Python et Node-RED
step "8/12 Environnements Python (simulateur, MLOps, MLflow) et Node-RED"
venv() {
  [ -x "/opt/floodwatch/venv/$1/bin/python" ] || python3 -m venv "/opt/floodwatch/venv/$1"
  "/opt/floodwatch/venv/$1/bin/pip" install -q --no-cache-dir --upgrade pip
  "/opt/floodwatch/venv/$1/bin/pip" install -q --no-cache-dir -r "$2"
}
venv simulator "$SRC/backend/simulator/requirements.txt"
venv trainer "$SRC/ml/requirements-trainer.txt"
venv mlflow "$SRC/ml/requirements-mlflow.txt"
NR=$(node -p "require('$SRC/backend/gateway/node-red/package.json').dependencies['node-red']")
npm ls -g --depth=0 2>/dev/null | grep -q "node-red@$NR\$" \
  || npm install -g --silent --unsafe-perm "node-red@$NR" >/dev/null

# ------------------------------------------------------------------ 9. services
step "9/12 Services systemd"
install -m 644 "$SRC"/backend/deploy/azure/systemd/*.service /etc/systemd/system/
systemctl daemon-reload
for s in mqtt-cloud mqtt-local node-red simulator mlflow trainer; do
  systemctl enable -q "floodwatch-$s"
  systemctl restart "floodwatch-$s"
done
systemctl enable -q floodwatch-wildfly

# ------------------------------------------------------------------ 10. WildFly
step "10/12 WildFly : construction de la version (Maven) et installation"
ARCHIVE=$(bash "$SRC/backend/deploy/azure/build-release.sh" | tail -1)
/opt/floodwatch/bin/deploy-release.sh "$ARCHIVE"

if [ "${PUBLIC:-1}" != 1 ]; then
  echo ">> PUBLIC=0 : installation locale terminée (ni DuckDNS, ni Let's Encrypt, ni pare-feu)"
  exit 0
fi

# ------------------------------------------------------------------ 11. DNS et certificat
step "11/12 DuckDNS ($DOMAIN -> $PUBLIC_IP) et certificat Let's Encrypt"
case "$DOMAIN" in
  *.duckdns.org)
    if [ ! -s "$ETC/duckdns.curl" ]; then
      read -rsp "Jeton DuckDNS (affiché sur duckdns.org) : " TOKEN < /dev/tty; echo
      (umask 077; printf 'url = "https://www.duckdns.org/update?domains=%s&token=%s&ip="\nsilent\n' \
        "${DOMAIN%.duckdns.org}" "$TOKEN" > "$ETC/duckdns.curl")
    fi
    [ "$(curl -K "$ETC/duckdns.curl")" = OK ] || { echo "DuckDNS refuse la mise à jour (nom ou jeton ?)" >&2; exit 1; }
    echo "*/5 * * * * root curl -K $ETC/duckdns.curl >/dev/null 2>&1" > /etc/cron.d/floodwatch-duckdns
    ;;
esac
for _ in $(seq 1 30); do
  [ "$(getent ahostsv4 "www.$DOMAIN" | awk 'NR==1{print $1}')" = "$PUBLIC_IP" ] && break
  sleep 10
done
certbot certonly --webroot -w "$VAR/acme" --non-interactive --agree-tos -m "$EMAIL" --keep-until-expiring \
  --cert-name floodwatch -d "$DOMAIN" -d "www.$DOMAIN" -d "admin.$DOMAIN" -d "api.$DOMAIN" -d "iam.$DOMAIN" \
  --deploy-hook /opt/floodwatch/bin/cert-hook.sh
# Première obtention déjà faite lors d'une exécution précédente : on réinstalle quand même le magasin
RENEWED_LINEAGE=/etc/letsencrypt/live/floodwatch /opt/floodwatch/bin/cert-hook.sh
systemctl enable --now certbot.timer >/dev/null 2>&1 || true

# ------------------------------------------------------------------ 12. pare-feu
step "12/12 Pare-feu de la VM (SSH, 80, 443, 8883)"
ufw allow OpenSSH >/dev/null; ufw allow 80/tcp >/dev/null; ufw allow 443/tcp >/dev/null; ufw allow 8883/tcp >/dev/null
ufw --force enable >/dev/null

cat <<EOT

FloodWatch est en ligne :
  https://www.$DOMAIN/     front-office (PWA citoyenne)
  https://admin.$DOMAIN/   back-office   (admin / mot de passe : sudo grep ^ADMIN_PASSWORD $ENV_FILE)
  https://api.$DOMAIN/api/health
  mqtts://$DOMAIN:8883     broker MQTT (AC privée : $ETC/tls/ca.crt)
État des services : systemctl list-units 'floodwatch-*'
MLflow (depuis votre poste) : ssh -L 5000:127.0.0.1:5000 <vm>, puis http://localhost:5000
EOT
