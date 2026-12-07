#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/deploy-release.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.1 – 2026-12-07   (Java 25 assuré par runtimes.sh avant la bascule)
#  Rôle     : installe une version (archive de build-release.sh) sur la VM, SANS COUPURE LONGUE
#             ET AVEC RETOUR ARRIÈRE :
#               1. extraction dans /opt/floodwatch/releases/<id> ;
#               2. configuration de CE serveur pour le domaine (wildfly/configure.sh, serveur
#                  embarqué : la version en service n'est pas touchée) ;
#               3. bascule atomique du lien /opt/jboss/wildfly, redémarrage de WildFly ;
#               4. contrôle de santé (GET /api/health) ; en cas d'échec, retour à la version
#                  précédente et code de sortie 1 (le CD échoue, la production reste saine) ;
#               5. on garde les 3 dernières versions.
#             Appelé par install.sh (première installation) et par le CD (GitHub Actions, ssh).
#  Usage    : sudo deploy-release.sh <archive.tar.gz>
# =============================================================================
set -euo pipefail
ARCHIVE=${1:?usage: deploy-release.sh <floodwatch-<id>.tar.gz>}
[ "$(id -u)" = 0 ] || exec sudo -- "$0" "$@"
ENV_FILE=/etc/floodwatch/floodwatch.env
RELEASES=/opt/floodwatch/releases
LINK=/opt/jboss/wildfly
KEEP=3
BASE_DOMAIN=$(sed -n 's/^BASE_DOMAIN=//p' "$ENV_FILE")
[ -n "$BASE_DOMAIN" ] || { echo "BASE_DOMAIN absent de $ENV_FILE" >&2; exit 1; }

ID=$(basename "$ARCHIVE" .tar.gz); ID=${ID#floodwatch-}
case "$ID" in *[!A-Za-z0-9._-]*|'') echo "nom d'archive invalide : $ARCHIVE" >&2; exit 1 ;; esac
PREV=$(readlink "$LINK" 2>/dev/null || true)
# Réinstaller la version en service : nouveau dossier, pour garder le retour arrière possible
[ "$PREV" != "$RELEASES/$ID/wildfly" ] || ID="$ID-$(date -u +%Y%m%d%H%M%S)"
DIR=$RELEASES/$ID
log() { printf '[deploy %s] %s\n' "$ID" "$*"; }

# Java 25 présent avant de configurer et de démarrer une version compilée pour lui (idempotent ;
# couvre aussi une VM dont update-services.sh date d'avant runtimes.sh)
RUNTIMES=/opt/floodwatch/src/backend/deploy/azure/runtimes.sh
[ ! -f "$RUNTIMES" ] || bash "$RUNTIMES"

# ---------------------------------------------------------------- 1. extraction
# (dossiers .tmp laissés par une installation interrompue : supprimés)
rm -rf "$RELEASES"/*.tmp && mkdir -p "$DIR.tmp"
trap 'rm -rf "$DIR.tmp"' EXIT
tar -xzf "$ARCHIVE" -C "$DIR.tmp"
mkdir -p "$DIR.tmp/wildfly/www"
cp -a "$DIR.tmp/frontend/frontoffice" "$DIR.tmp/frontend/backoffice" "$DIR.tmp/frontend/shared" "$DIR.tmp/wildfly/www/"
chown -R floodwatch:floodwatch "$DIR.tmp"

# ---------------------------------------------------------------- 2. configuration (serveur arrêté)
log "configuration pour $BASE_DOMAIN ($(sed -n 's/^wildfly=//p' "$DIR.tmp/VERSION"))"
rm -f /tmp/postgresql.jar
# TLS_KEYSTORE fictif : le serveur embarqué ne doit pas ouvrir le vrai magasin (mot de passe absent
# ici) ; le chemin écrit dans standalone.xml reste l'expression ${env.TLS_KEYSTORE}, lue au démarrage.
sudo -u floodwatch env BASE_DOMAIN="$BASE_DOMAIN" JBOSS_HOME="$DIR.tmp/wildfly" TLS_KEYSTORE=/nonexistent/web.p12 \
  PG_DRIVER="$DIR.tmp/drivers/postgresql.jar" sh "$DIR.tmp/middleware-wildfly/configure.sh" >"$DIR.tmp/configure.log" 2>&1 \
  || { tail -40 "$DIR.tmp/configure.log" >&2; rm -f /tmp/postgresql.jar; exit 1; }
rm -f /tmp/postgresql.jar
rm -rf "$DIR.tmp/wildfly/standalone/configuration/standalone_xml_history" "$DIR.tmp/wildfly/standalone/tmp"
rm -rf "$DIR" && mv "$DIR.tmp" "$DIR"

# ---------------------------------------------------------------- 3. bascule
mkdir -p "$(dirname "$LINK")"
ln -sfn "$DIR/wildfly" "$LINK.new" && mv -Tf "$LINK.new" "$LINK"
log "bascule : ${PREV:-aucune} -> $DIR/wildfly"
systemctl restart floodwatch-wildfly

# ---------------------------------------------------------------- 4. santé
healthy() {
  for _ in $(seq 1 60); do
    # « localhost » : alias de api-host servi en HTTP, sans redirection (add-api.cli)
    if curl -fs -o /dev/null --max-time 5 -H 'Host: localhost' http://127.0.0.1/api/health; then return 0; fi
    sleep 3
  done
  return 1
}
if healthy; then
  log "en service"
else
  log "ÉCHEC du contrôle de santé"
  journalctl -u floodwatch-wildfly -n 60 --no-pager >&2 || true
  if [ -n "$PREV" ] && [ "$PREV" != "$DIR/wildfly" ]; then
    ln -sfn "$PREV" "$LINK.new" && mv -Tf "$LINK.new" "$LINK"
    systemctl restart floodwatch-wildfly
    healthy && log "retour à la version précédente : $PREV" || log "la version précédente ne répond pas non plus"
  fi
  exit 1
fi

# ---------------------------------------------------------------- 5. ménage
# (boucle et non « ls | grep » : avec une seule version, grep ne trouve rien, renvoie 1, et
#  pipefail arrêtait le script après une installation réussie)
current=$(basename "$(dirname "$(readlink "$LINK")")")
n=0
for old in $(ls -1t "$RELEASES"); do
  [ "$old" = "$current" ] && continue
  n=$((n + 1))
  [ "$n" -ge "$KEEP" ] && rm -rf "${RELEASES:?}/$old"
done
exit 0
