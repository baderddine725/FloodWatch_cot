#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/update-services.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.1 – 2026-12-07   (runtimes.sh : Java 25 et Node.js 26.14.0 maintenus à jour)
#  Rôle     : met à jour, sur la VM, tout ce qui N'EST PAS WildFly (deploy-release.sh s'en charge) :
#             le dépôt /opt/floodwatch/src est amené au commit déployé, puis on ne redémarre QUE
#             les services dont les fichiers ont changé :
#               backend/deploy/mosquitto, azure/mosquitto-cloud.conf  -> floodwatch-mqtt-cloud
#               backend/gateway/mosquitto, azure/mosquitto-local.conf -> floodwatch-mqtt-local
#               backend/gateway (Node-RED, stations.json)             -> floodwatch-node-red
#               backend/simulator, backend/gateway/stations.json      -> floodwatch-simulator
#               ml/ (code, dépendances)                               -> floodwatch-trainer
#               ml/requirements-mlflow.txt                            -> floodwatch-mlflow
#               azure/systemd/<unité>                                 -> <unité> (+ daemon-reload)
#             Les dépendances (pip, Node-RED) sont réinstallées si leur fichier de versions a
#             changé : c'est ainsi qu'une mise à jour Dependabot arrive en production.
#             Les scripts d'exploitation (/opt/floodwatch/bin) sont rafraîchis à chaque fois.
#  Usage    : sudo update-services.sh <commit>      (appelé par le CD avant deploy-release.sh)
# =============================================================================
set -euo pipefail
SHA=${1:?usage: update-services.sh <commit>}
[ "$(id -u)" = 0 ] || exec sudo -- "$0" "$@"
case "$SHA" in *[!0-9a-f]*|'') echo "commit invalide : $SHA" >&2; exit 1 ;; esac
SRC=/opt/floodwatch/src
AZ=$SRC/backend/deploy/azure
log() { printf '[services] %s\n' "$*"; }

OLD=$(git -C "$SRC" rev-parse HEAD)
git -C "$SRC" fetch -q origin
git -C "$SRC" reset -q --hard "$SHA"
CHANGED=$(git -C "$SRC" diff --name-only "$OLD" "$SHA")
changed() { printf '%s\n' "$CHANGED" | grep -Eq "$1"; }
log "dépôt : ${OLD:0:12} -> ${SHA:0:12} ($(printf '%s\n' "$CHANGED" | grep -c . || true) fichiers modifiés)"

install -m 755 "$AZ/deploy-release.sh" "$AZ/cert-hook.sh" "$AZ/update-services.sh" /opt/floodwatch/bin/

# ---------------------------------------------------------------- Java et Node.js
bash "$AZ/runtimes.sh"

# ---------------------------------------------------------------- dépendances
pipreq() {   # <venv> <fichier de dépendances>
  # (les lignes « changed … && … » ne s'arrêtent pas sous set -e quand rien n'a changé)
  "/opt/floodwatch/venv/$1/bin/pip" install -q --no-cache-dir -r "$SRC/$2"
  log "dépendances Python : $1"
}
changed '^backend/simulator/requirements' && pipreq simulator backend/simulator/requirements.txt
changed '^(ml/requirements(-trainer)?\.txt|backend/simulator/requirements)' && pipreq trainer ml/requirements-trainer.txt
changed '^ml/requirements-mlflow\.txt' && pipreq mlflow ml/requirements-mlflow.txt
if changed '^backend/gateway/node-red/package\.json'; then
  NR=$(node -p "require('$SRC/backend/gateway/node-red/package.json').dependencies['node-red']")
  npm install -g --silent --unsafe-perm "node-red@$NR" >/dev/null
  log "Node-RED $NR"
fi

# ---------------------------------------------------------------- unités systemd
if changed '^backend/deploy/azure/systemd/'; then
  install -m 644 "$AZ"/systemd/*.service /etc/systemd/system/
  systemctl daemon-reload
fi

# ---------------------------------------------------------------- redémarrages ciblés
restart() { systemctl restart "floodwatch-$1"; log "redémarré : floodwatch-$1"; }
changed '^backend/deploy/(mosquitto/|azure/mosquitto-cloud|azure/systemd/floodwatch-mqtt-cloud)' && restart mqtt-cloud
changed '^backend/(gateway/mosquitto/|deploy/azure/mosquitto-local|deploy/azure/systemd/floodwatch-mqtt-local)' && restart mqtt-local
changed '^backend/(gateway/(node-red/|stations\.json)|deploy/azure/systemd/floodwatch-node-red)' && restart node-red
changed '^backend/(simulator/|gateway/stations\.json|deploy/azure/systemd/floodwatch-simulator)' && restart simulator
changed '^(ml/requirements-mlflow|backend/deploy/azure/systemd/floodwatch-mlflow)' && restart mlflow
changed '^(ml/(forecast|river|requirements)|backend/simulator/|backend/deploy/azure/systemd/floodwatch-trainer)' && restart trainer
log "terminé"
