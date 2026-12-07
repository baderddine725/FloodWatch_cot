#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/runtimes.sh
#  Équipe   : FloodWatch – Auteur : Ksontini Amine
#  Créé le  : 2026-12-07          Modifié le : 2026-12-07          Version : 1.0
#  Rôle     : installe sur la VM les environnements d'exécution aux versions du projet,
#             seule source de vérité côté VM :
#               - Java 25 (LTS) : paquet Ubuntu openjdk-25-jdk-headless, choisi comme « java »
#                 par défaut (WildFly, Maven, test de fumée) ;
#               - Node.js 26.14.0 (LTS « Lithium ») : archive officielle de nodejs.org, somme
#                 SHA-256 vérifiée, installée sous /usr/local (là où npm -g met Node-RED).
#             Idempotent : ne fait rien si les bonnes versions sont déjà là. Appelé par
#             install.sh (première installation) et update-services.sh (chaque déploiement),
#             ce qui fait aussi monter de version une VM déjà installée.
#  Usage    : sudo bash runtimes.sh
# =============================================================================
set -euo pipefail
JAVA_MAJOR=25
NODE_VERSION=26.14.0
[ "$(id -u)" = 0 ] || exec sudo -- bash "$0" "$@"
export DEBIAN_FRONTEND=noninteractive
log() { printf '[runtimes] %s\n' "$*"; }

# ---------------------------------------------------------------- Java
if ! dpkg -s "openjdk-$JAVA_MAJOR-jdk-headless" >/dev/null 2>&1; then
  apt-get update -q
  apt-get install -y -q "openjdk-$JAVA_MAJOR-jdk-headless" >/dev/null
  log "Java $JAVA_MAJOR installé"
fi
JDK=$(ls -d /usr/lib/jvm/java-"$JAVA_MAJOR"-openjdk-* | head -1)
for tool in java javac; do update-alternatives --set "$tool" "$JDK/bin/$tool" >/dev/null; done

# ---------------------------------------------------------------- Node.js
if [ "$(/usr/local/bin/node --version 2>/dev/null)" != "v$NODE_VERSION" ]; then
  case "$(dpkg --print-architecture)" in
    amd64) ARCH=x64 ;;
    arm64) ARCH=arm64 ;;
    *) echo "architecture non prise en charge : $(dpkg --print-architecture)" >&2; exit 1 ;;
  esac
  TAR="node-v$NODE_VERSION-linux-$ARCH.tar.xz"
  TMP=$(mktemp -d)
  trap 'rm -rf "$TMP"' EXIT
  curl -fsSL -o "$TMP/$TAR" "https://nodejs.org/dist/v$NODE_VERSION/$TAR"
  curl -fsSL -o "$TMP/SHASUMS256.txt" "https://nodejs.org/dist/v$NODE_VERSION/SHASUMS256.txt"
  (cd "$TMP" && grep " $TAR\$" SHASUMS256.txt | sha256sum -c --quiet -)
  # Les paquets nodejs / npm d'Ubuntu (anciennes installations) feraient doublon
  apt-get remove -y -q nodejs npm >/dev/null 2>&1 || true
  tar -xJf "$TMP/$TAR" -C /usr/local --strip-components=1 \
      --exclude=CHANGELOG.md --exclude=LICENSE --exclude=README.md
  hash -r
  log "Node.js $(/usr/local/bin/node --version) installé"
  # Node-RED (npm -g) est réinstallé sur le nouveau Node s'il était déjà présent
  if [ -d /usr/local/lib/node_modules/node-red ]; then
    NR=$(/usr/local/bin/node -p "require('/usr/local/lib/node_modules/node-red/package.json').version")
    /usr/local/bin/npm install -g --silent --unsafe-perm "node-red@$NR" >/dev/null
    systemctl try-restart floodwatch-node-red 2>/dev/null || true
    log "Node-RED $NR réinstallé pour Node.js $NODE_VERSION"
  fi
fi
log "Java $("$JDK/bin/java" -version 2>&1 | awk -F'"' 'NR==1{print $2}'), Node.js $(/usr/local/bin/node --version)"
