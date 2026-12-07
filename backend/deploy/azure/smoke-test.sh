#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/smoke-test.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.1 – 2026-12-07   (TLS 1.3 seul, HSTS preload, Java 25)
#  Rôle     : test de fumée d'une VERSION (archive de build-release.sh), dans la CI :
#             on la configure et on la DÉMARRE comme sur la VM (mêmes scripts jboss-cli),
#             puis on vérifie ce qu'un navigateur verrait. C'est ce test qui rend sûre la
#             migration automatique d'un correctif (WildFly 42.0.x, pilote JDBC…) : une
#             version qui ne démarre pas, ne déploie pas le WAR ou casse le TLS est refusée
#             AVANT d'arriver sur la VM.
#               - démarrage sans erreur, WAR déployé, base joignable (GET /api/health) ;
#               - HTTPS servi par WildFly (Elytron) : www, admin, api ; iam limité à /api/auth ;
#               - HTTP redirigé vers HTTPS ; HSTS preload ; TLS 1.3 seul ; repli SPA ;
#                 Service Worker jamais en cache.
#  Usage    : smoke-test.sh <archive.tar.gz>
#  Prérequis: Java 25, curl ; PostgreSQL joignable (DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD)
# =============================================================================
set -euo pipefail
ARCHIVE=$(realpath "${1:?usage: smoke-test.sh <archive.tar.gz>}")
D=floodwatch.test
W=$(mktemp -d)
SUDO=; [ "$(id -u)" = 0 ] || SUDO=sudo
fail() { echo "ÉCHEC : $*" >&2; echo "--- server.log (fin) ---" >&2; tail -60 "$W/server.log" >&2 || true; exit 1; }
stop() { [ -x "$W/wildfly/bin/jboss-cli.sh" ] && "$W/wildfly/bin/jboss-cli.sh" --connect --command=:shutdown >/dev/null 2>&1 || true; }
trap stop EXIT

# ---------------------------------------------------------------- 1. installation (comme deploy-release.sh)
tar -xzf "$ARCHIVE" -C "$W"
mkdir -p "$W/wildfly/www"
cp -a "$W/frontend/frontoffice" "$W/frontend/backoffice" "$W/frontend/shared" "$W/wildfly/www/"
# Les hôtes virtuels servent /opt/jboss/wildfly/www/… (hosts/*.properties) : même lien que sur la VM
$SUDO mkdir -p /opt/jboss /var/lib/floodwatch/acme/.well-known/acme-challenge
$SUDO ln -sfn "$W/wildfly" /opt/jboss/wildfly
echo "== configuration jboss-cli pour $D ($(sed -n 's/^wildfly=//p' "$W/VERSION"))"
BASE_DOMAIN=$D JBOSS_HOME="$W/wildfly" PG_DRIVER="$W/drivers/postgresql.jar" TLS_KEYSTORE=/nonexistent/web.p12 \
  sh "$W/middleware-wildfly/configure.sh" > "$W/configure.log" 2>&1 || { tail -40 "$W/configure.log"; exit 1; }

# ---------------------------------------------------------------- 2. certificat de test et démarrage
SAN="dns:$D,dns:www.$D,dns:admin.$D,dns:api.$D,dns:iam.$D"
keytool -genkeypair -alias web -keyalg EC -groupname secp256r1 -validity 2 -dname "CN=$D" -ext "SAN=$SAN" \
  -storetype PKCS12 -keystore "$W/web.p12" -storepass smoke-test -keypass smoke-test >/dev/null 2>&1
echo "== démarrage"
env TLS_KEYSTORE="$W/web.p12" TLS_KEYSTORE_PASSWORD=smoke-test \
    DB_HOST="${DB_HOST:-127.0.0.1}" DB_PORT="${DB_PORT:-5432}" DB_NAME="${DB_NAME:-floodwatch}" \
    DB_USER="${DB_USER:-floodwatch}" DB_PASSWORD="${DB_PASSWORD:-floodwatch}" \
    JWT_SECRET="$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')" ML_MODELS_DIR="$W/ml/models" \
    JAVA_OPTS="-Xms256m -Xmx768m -Djava.net.preferIPv4Stack=true -Duser.timezone=UTC" \
    "$W/wildfly/bin/standalone.sh" -b 127.0.0.1 > "$W/server.log" 2>&1 &

health=
for _ in $(seq 1 90); do
  health=$(curl -fs --max-time 3 -H 'Host: localhost' http://127.0.0.1:8080/api/health || true)
  [ -n "$health" ] && break
  sleep 2
done
[ -n "$health" ] || fail "l'API ne répond pas (GET /api/health)"
echo "   $health"
echo "$health" | grep -q '"database":true' || fail "base de données injoignable"
grep -q "WFLYSRV0025" "$W/server.log" || fail "WildFly n'a pas fini de démarrer sans erreur (WFLYSRV0025 absent)"
grep -q 'Deployed "api-1.0.war"' "$W/server.log" || fail "api-1.0.war non déployé"

# ---------------------------------------------------------------- 3. ce que voit un navigateur
R=(--resolve "www.$D:8443:127.0.0.1" --resolve "admin.$D:8443:127.0.0.1" --resolve "api.$D:8443:127.0.0.1"
   --resolve "iam.$D:8443:127.0.0.1" --resolve "www.$D:8080:127.0.0.1")
code() { curl -sk -o /dev/null -w '%{http_code}' "${R[@]}" "$@"; }
check() { local want=$1 got; shift; got=$(code "$@"); [ "$got" = "$want" ] || fail "$* : HTTP $got, attendu $want"; echo "   $want  $*"; }
echo "== contrôles HTTP(S)"
check 200 "https://www.$D:8443/"
check 200 "https://admin.$D:8443/"
check 200 "https://api.$D:8443/api/stations"
check 404 "https://iam.$D:8443/api/stations"
check 302 "http://www.$D:8080/carte?x=1"
curl -sk "${R[@]}" "https://www.$D:8443/une/route/du/client" | grep -qi '<!doctype html' || fail "repli SPA absent"
echo "   SPA  https://www.$D:8443/une/route/du/client -> index.html"
headers=$(curl -skI "${R[@]}" "https://www.$D:8443/")
echo "$headers" | grep -qiE '^strict-transport-security: max-age=31536000; includeSubDomains; preload' \
  || fail "HSTS absent ou sans includeSubDomains / preload"
curl -skI "${R[@]}" "https://www.$D:8443/sw.js" | grep -qi '^cache-control: no-cache, no-store' || fail "sw.js mis en cache"
curl -sk --tls-max 1.2 -o /dev/null "${R[@]}" "https://api.$D:8443/api/health" 2>/dev/null \
  && fail "TLS 1.2 accepté (TLS 1.3 uniquement attendu)"
curl -sk --tlsv1.3 -o /dev/null "${R[@]}" "https://api.$D:8443/api/health" || fail "TLS 1.3 refusé"
echo "   HSTS (preload), Service Worker non mis en cache, TLS 1.3 seul (TLS 1.2 refusé)"
echo "== version saine : $(sed -n 's/^id=//p' "$W/VERSION") (WildFly $(sed -n 's/^wildfly=//p' "$W/VERSION"))"
