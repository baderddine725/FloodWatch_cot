/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : firmware – back-end & IoT
 *  Fichier   : firmware/include/station_config.wokwi.h
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 *  Configuration de la station virtuelle Wokwi (pio run -e wokwi). Elle reprend l'exemple
 *  (mêmes broches, même étalonnage) et ne change que le réseau. Aucun secret ici.
 *
 *  Par défaut, pas de broker : la règle de sécurité locale se démontre sans Cloud.
 *  Pour essayer un broker, créer include/station_config.wokwi.local.h (ignoré par git) :
 *  voir firmware/README.md, section 5.
 */
#pragma once

#include "station_config.example.h"

#undef WIFI_SSID
#undef WIFI_PASSWORD
#undef MQTT_HOST
#define WIFI_SSID         "Wokwi-GUEST"   // point d'accès virtuel de Wokwi, ouvert
#define WIFI_PASSWORD     ""
#define MQTT_HOST         ""              // vide = station autonome, sans broker

#if __has_include("station_config.wokwi.local.h")
#include "station_config.wokwi.local.h"
#endif
