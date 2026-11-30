#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/cert-hook.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.0 – 2026-11-30
#  Rôle     : « deploy hook » de certbot : après chaque obtention ou renouvellement du certificat
#             Let's Encrypt, le convertit en magasin PKCS12 pour WildFly (Elytron) et le fait
#             relire À CHAUD (key-store:load + key-manager:init) : aucune coupure.
#             Le renouvellement lui-même est fait par le minuteur certbot.timer d'Ubuntu.
#  Appel    : certbot ... --deploy-hook /opt/floodwatch/bin/cert-hook.sh  (RENEWED_LINEAGE fourni)
#             ou à la main : sudo RENEWED_LINEAGE=/etc/letsencrypt/live/<nom> cert-hook.sh
# =============================================================================
set -euo pipefail
LIVE=${RENEWED_LINEAGE:?RENEWED_LINEAGE (dossier /etc/letsencrypt/live/<nom>) attendu}
TLS=/etc/floodwatch/tls
TLS_KEYSTORE_PASSWORD=$(sed -n 's/^TLS_KEYSTORE_PASSWORD=//p' /etc/floodwatch/floodwatch.env)
export TLS_KEYSTORE_PASSWORD

openssl pkcs12 -export -name web -in "$LIVE/fullchain.pem" -inkey "$LIVE/privkey.pem" \
  -passout env:TLS_KEYSTORE_PASSWORD -out "$TLS/web.p12.new"
chown floodwatch:floodwatch "$TLS/web.p12.new"
chmod 600 "$TLS/web.p12.new"
mv -f "$TLS/web.p12.new" "$TLS/web.p12"

if systemctl is-active --quiet floodwatch-wildfly; then
  if ! sudo -u floodwatch /opt/jboss/wildfly/bin/jboss-cli.sh --connect \
       --commands="/subsystem=elytron/key-store=web-ks:load,/subsystem=elytron/key-manager=web-km:init" >/dev/null; then
    systemctl restart floodwatch-wildfly
  fi
fi
echo "certificat web installé : $(openssl x509 -in "$LIVE/cert.pem" -noout -subject -enddate | tr '\n' ' ')"
