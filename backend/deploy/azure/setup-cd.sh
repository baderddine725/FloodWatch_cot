#!/usr/bin/env bash
# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : backend/deploy/azure/setup-cd.sh
#  Équipe   : FloodWatch – Guesmi Baderddine
#  Version  : 1.0 – 2026-11-30
#  Rôle     : prépare la VM au déploiement continu (.github/workflows/deploy.yml) :
#               - compte « deploy », SANS mot de passe, connexion par une clé SSH dédiée au CD
#                 (option « restrict » : ni terminal, ni redirection de ports) ;
#               - sudo limité à DEUX commandes : update-services.sh et deploy-release.sh ;
#               - affiche les trois secrets à créer dans GitHub (Settings -> Secrets and
#                 variables -> Actions) : AZURE_VM_HOST, AZURE_VM_SSH_KEY, AZURE_VM_KNOWN_HOSTS.
#             La clé privée n'est écrite nulle part sur la VM : elle n'est affichée qu'une fois.
#             Rejouable : relancer génère une NOUVELLE clé (l'ancienne est révoquée).
#  Usage    : sudo bash setup-cd.sh [nom-ou-ip-public]
# =============================================================================
set -euo pipefail
[ "$(id -u)" = 0 ] || exec sudo -- bash "$0" "$@"
HOST=${1:-$(sed -n 's/^BASE_DOMAIN=//p' /etc/floodwatch/floodwatch.env)}
AZ=/opt/floodwatch/src/backend/deploy/azure
install -m 755 "$AZ/deploy-release.sh" "$AZ/cert-hook.sh" "$AZ/update-services.sh" /opt/floodwatch/bin/

id deploy >/dev/null 2>&1 || useradd --create-home --shell /bin/bash deploy
passwd -l deploy >/dev/null
cat > /etc/sudoers.d/floodwatch-deploy <<'EOT'
# Déploiement continu (GitHub Actions) : deux commandes, rien d'autre
deploy ALL=(root) NOPASSWD: /opt/floodwatch/bin/update-services.sh *, /opt/floodwatch/bin/deploy-release.sh *
EOT
chmod 440 /etc/sudoers.d/floodwatch-deploy
visudo -cq -f /etc/sudoers.d/floodwatch-deploy

T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
ssh-keygen -q -t ed25519 -N '' -C "github-actions@floodwatch" -f "$T/key"
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
echo "restrict $(cat "$T/key.pub")" > /home/deploy/.ssh/authorized_keys
chown deploy:deploy /home/deploy/.ssh/authorized_keys && chmod 600 /home/deploy/.ssh/authorized_keys

cat <<EOT

Compte « deploy » prêt. Dans GitHub : dépôt -> Settings -> Secrets and variables -> Actions ->
New repository secret, créer ces TROIS secrets (copier exactement, lignes BEGIN/END comprises) :

----- AZURE_VM_HOST -----
$HOST

----- AZURE_VM_KNOWN_HOSTS -----
$HOST $(cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub)

----- AZURE_VM_SSH_KEY -----
$(cat "$T/key")

Cette clé privée n'est conservée nulle part sur la VM : si elle est perdue, relancer ce script.
EOT
