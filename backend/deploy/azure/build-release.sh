#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/build-release.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.0 – 2026-11-30
#  Rôle     : construit une VERSION déployable du middleware, sans Docker :
#               floodwatch-<id>.tar.gz
#                 wildfly/            WildFly ${version.wildfly} (Maven Central) + api-1.0.war
#                 drivers/            pilote JDBC PostgreSQL
#                 middleware-wildfly/ scripts jboss-cli (configure.sh, add-*.cli, hosts/)
#                 frontend/           les deux PWA et leurs ressources communes
#                 VERSION             identifiant, commit, versions de WildFly et de Java
#             La configuration propre au domaine est appliquée à l'installation
#             (deploy-release.sh), pas ici : la même archive sert la CI et la VM.
#  Usage    : build-release.sh [id] [dossier-de-sortie]
#             id : défaut = commit court (git), sinon horodatage
#  Prérequis: JDK 25 et Maven 3.9 (CI : setup-java ; VM : install.sh)
# =============================================================================
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
ID=${1:-$(git -C "$ROOT" rev-parse --short=12 HEAD 2>/dev/null || date -u +%Y%m%d%H%M%S)}
OUT=${2:-$ROOT/middleware/server/target}
case "$ID" in *[!A-Za-z0-9._-]*) echo "identifiant de version invalide : $ID" >&2; exit 1 ;; esac

mvn -B -q -f "$ROOT/middleware/pom.xml" ${MAVEN_ARGS:-} package
SERVER=$ROOT/middleware/server/target
# Version RÉELLEMENT provisionnée (version.txt de la distribution), pas celle lue dans le pom :
# une surcharge -Dversion.wildfly=… (essai d'une migration) doit se voir dans VERSION.
WILDFLY_VERSION=$(grep -o '[0-9][0-9.]*\.Final' "$SERVER/wildfly/version.txt" | head -1)

STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT
mkdir -p "$STAGE/release"
cp -a "$SERVER/wildfly" "$SERVER/drivers" "$STAGE/release/"
cp -a "$ROOT/middleware/wildfly" "$STAGE/release/middleware-wildfly"
cp -a "$ROOT/frontend" "$STAGE/release/frontend"
rm -f "$STAGE/release/frontend/README.md"
cat > "$STAGE/release/VERSION" <<EOT
id=$ID
commit=$(git -C "$ROOT" rev-parse HEAD 2>/dev/null || echo inconnu)
wildfly=$WILDFLY_VERSION
built=$(date -u +%Y-%m-%dT%H:%M:%SZ)
EOT
mkdir -p "$OUT"
tar -czf "$OUT/floodwatch-$ID.tar.gz" -C "$STAGE/release" .
echo "$OUT/floodwatch-$ID.tar.gz"
