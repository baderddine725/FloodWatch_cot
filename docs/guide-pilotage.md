# Manuel utilisateur – FloodWatch Pilotage

Adresse : `https://admin.<domaine>/`, installable comme application. Connexion avec le compte fourni par
l'administrateur.

## Supervision
- Les **tuiles** affichent les stations en ligne, les barrières fermées, les alertes actives et le risque maximal.
- Chaque **carte de station** montre une jauge (seuils jaune, orange, rouge et critique), le niveau, la tendance,
  le temps avant débordement, l'indice de risque et l'état des actionneurs. Un clic ouvre la fiche.
- Le fil **Événements en direct** liste les changements de niveau, les alertes et les commandes en temps réel.

## Alertes
Types : niveau d'eau, station muette (3 messages de vie manqués), capteur défaillant, sécurité locale
(la station a fermé seule). **Acquittez** une alerte pour signaler sa prise en charge. L'historique est
dans l'onglet « Historique ».

## Fiche station
- Courbe du niveau et de la pluie (15 min à 24 h) avec les seuils.
- **Commande à distance** : barrière, feu, sirène, période de mesure. Toute commande manuelle fait passer la
  station en mode **Manuel** : l'automatisme Cloud est suspendu jusqu'au retour en **Auto**. La règle de sécurité
  locale reste toujours active, et une ouverture est refusée par la station si l'eau dépasse le seuil rouge.
- Chaque commande est suivie : en attente, acquittée, ou échec (station hors ligne, délai dépassé, verrou de sécurité).
- **Administrateurs** : nom, adresse, seuils et périodes. L'enregistrement publie la configuration vers la station.

- **Expliquer la situation** : résumé en français de l'état de la station, avec les valeurs utilisées. La mention
  « Texte généré par IA, à vérifier » ou « Texte automatique » indique d'où vient le texte.
- Le badge **Station simulée** distingue les stations du simulateur des vraies stations.

## Bulletins
« Préparer un bulletin » crée un brouillon en français et en arabe. Relisez-le, corrigez-le, vérifiez l'aperçu,
puis publiez. Le texte arabe doit être relu par une personne qui parle arabe. Un bulletin publié est visible par
tous les citoyens et ne peut plus être modifié.

## Simulation (administrateurs)
Choisissez un scénario : temps calme, pluie faible, orage, crue éclair, capteur en panne ou saison des pluies.
Une confirmation est demandée avant les scénarios qui créent de vraies alertes et notifications. Seules les
stations simulées sont concernées. « Retour à la normale » relance la saison des pluies, le mode habituel.
Une station en mode **Manuel** ne ferme pas sa barrière toute seule : repassez-la en **Auto** avant la démonstration.

## KPI
Délai détection → fermeture (objectif < 5 s), durée de fermeture, disponibilité par station,
inondations par station, alertes par niveau et par type, taux d'acquittement des commandes (24 h, 7 j, 30 j).

## Comptes (administrateurs) et réglages
Créez, désactivez ou supprimez des comptes opérateur ou administrateur. Les comptes créés par les citoyens
apparaissent avec le rôle « Citoyen », sans accès au pilotage. Dans « Réglages », activez les
notifications pour recevoir toutes les alertes sur cet appareil et envoyez une notification de test.
