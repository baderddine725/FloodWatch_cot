# =============================================================================
#  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Couche    : passerelle – back-end & IoT
#  Fichier   : backend/gateway/node-red/Dockerfile
#  Équipe    : FloodWatch – Auteur : Ksontini Amine
#  Créé le   : 2026-11-03          Modifié le : 2026-12-07          Version : 1.1
#  Rôle      : passerelle Node-RED (Raspberry Pi simulé). Contexte de build : backend/gateway/
#              (flux, réglages et registre des stations copiés dans /gateway).
#  v1.1      : Node.js 26.14.0 LTS. L'image officielle nodered/node-red n'existe pas encore
#              pour Node 26 : Node-RED est installé ici sur l'image node officielle, à la
#              version de node-red/package.json (la même que sur la VM Azure).
# =============================================================================
FROM node:26.14.0-trixie-slim
COPY node-red/package.json /tmp/node-red-package.json
RUN NR=$(node -p "require('/tmp/node-red-package.json').dependencies['node-red']") \
 && npm install -g --omit=dev --no-fund --no-audit "node-red@$NR" \
 && npm cache clean --force \
 && rm /tmp/node-red-package.json \
 && mkdir -p /data && chown node:node /data
COPY --chown=node:node node-red/flows.json node-red/settings.js /gateway/node-red/
COPY --chown=node:node stations.json /gateway/
# NODE_PATH : settings.js y trouve bcryptjs, fourni avec Node-RED
ENV TZ=UTC GATEWAY_DIR=/gateway NODE_RED_USER_DIR=/data \
    NODE_PATH=/usr/local/lib/node_modules/node-red/node_modules
# Utilisateur « node » (uid 1000, comme node-red dans l'ancienne image : le volume /data reste lisible)
USER node
WORKDIR /data
EXPOSE 1880
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=6 \
    CMD node -e "require('http').get('http://127.0.0.1:1880/health', r => process.exit(r.statusCode === 200 ? 0 : 1)).on('error', () => process.exit(1))"
ENTRYPOINT ["node-red"]
CMD ["--settings", "/gateway/node-red/settings.js"]
