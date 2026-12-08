# =============================================================================
#  Module   : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Fichier  : middleware/Dockerfile
#  Équipe   : FloodWatch – Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed
#  Version  : 3.1 – 2026-12-07   (Java 25)
#  Rôle     : image du middleware pour le DÉVELOPPEMENT LOCAL (docker compose).
#             Le déploiement Azure n'utilise pas Docker : il installe le MÊME serveur,
#             provisionné par Maven (module server), comme service systemd.
#             v3.0 : plus d'image quay.io/wildfly. La version de WildFly vient du pom parent
#             (version.wildfly), seule source de vérité ; WildFly termine lui-même le TLS
#             (ports 80 et 443, wildfly/add-tls.cli) : plus de Nginx devant lui.
#  Java     : 25 (LTS), recommandé par WildFly. WildFly 42 ne revendique la compatibilité Jakarta EE 11
#             (TCK) que sur Java SE 17 et 21 : Java 25 est supporté et testé, mais hors TCK.
# =============================================================================

# ---- 1. Compilation Maven, tests unitaires et provisionnement de WildFly ----
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src
COPY pom.xml .
COPY core/pom.xml core/pom.xml
COPY iam/pom.xml iam/pom.xml
COPY api/pom.xml api/pom.xml
COPY server/pom.xml server/pom.xml
COPY core/src core/src
COPY iam/src iam/src
COPY api/src api/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package

# ---- 2. Serveur d'applications ----
FROM eclipse-temurin:25-jre
# Domaine de base : les alias des hôtes virtuels sont écrits dans standalone.xml
# à la construction de l'image (docker compose build prend la valeur de backend/deploy/.env).
ARG BASE_DOMAIN=floodwatch.local
RUN useradd --system --uid 10002 --home-dir /opt/jboss jboss
COPY --from=build /src/server/target/wildfly /opt/jboss/wildfly
COPY --from=build /src/server/target/drivers/postgresql.jar /tmp/postgresql.jar
COPY wildfly /tmp/wildfly
# Racine des front-ends servis par Undertow (montée depuis frontend/ par docker compose)
# et dossier du défi ACME (vide en local : il ne sert que sur une VM publique).
RUN mkdir -p /opt/jboss/wildfly/www/frontoffice /opt/jboss/wildfly/www/backoffice /opt/jboss/wildfly/www/shared \
             /var/lib/floodwatch/acme/.well-known/acme-challenge \
 && BASE_DOMAIN=${BASE_DOMAIN} /tmp/wildfly/configure.sh \
 && rm -rf /opt/jboss/wildfly/standalone/configuration/standalone_xml_history \
           /opt/jboss/wildfly/standalone/log /opt/jboss/wildfly/standalone/tmp /tmp/wildfly /tmp/postgresql.jar \
 && chown -R jboss:jboss /opt/jboss/wildfly/standalone
USER jboss
ENV JAVA_OPTS="-Xms256m -Xmx768m -Djava.net.preferIPv4Stack=true -Duser.timezone=UTC"
# Docker autorise les ports < 1024 sans root dans un conteneur (ip_unprivileged_port_start=0)
EXPOSE 80 443
CMD ["/opt/jboss/wildfly/bin/standalone.sh", "-b", "0.0.0.0", "-Djboss.http.port=80", "-Djboss.https.port=443"]
