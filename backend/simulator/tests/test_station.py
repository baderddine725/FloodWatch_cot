# =============================================================================
#  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Couche    : simulateur – tests
#  Fichier   : backend/simulator/tests/test_station.py
#  Équipe    : FloodWatch – Auteur : Ksontini Amine
#  Créé le   : 2026-11-03          Modifié le : 2027-01-02          Version : 1.1
# =============================================================================
"""Logique de la station virtuelle, sans broker : règle de sécurité locale, verrou, commandes,
publications (TD retenue, LWT, acquittements)."""
import json
from dataclasses import replace

from fwsim.config import BUILTIN_STATIONS
from fwsim.scenarios import SCENARIOS, scenario_for
from fwsim.station import VirtualStation
from fwsim.wot import validate_thing_description


def make(cfg, fake_mqtt):
    return VirtualStation(BUILTIN_STATIONS["underpass-01"], cfg, seed=1, mqtt_service=fake_mqtt)


def test_local_safety_closes_barrier_at_red_threshold(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st.level = 17.2  # 86 % de 20 cm
    assert st.local_safety_rule(now=0)
    assert (st.barrier, st.light, st.siren, st.local_safety) == ("CLOSED", "RED", True, True)


def test_reopening_only_after_delay_below_orange(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st.level = 18
    st.local_safety_rule(now=0)
    st.level = 11  # 55 % < orange
    assert not st.local_safety_rule(now=1)
    assert not st.local_safety_rule(now=60)   # 59 s : encore fermé
    assert st.barrier == "CLOSED"
    assert st.local_safety_rule(now=61.5)     # > 60 s : réouverture
    assert (st.barrier, st.light, st.local_safety) == ("OPEN", "ORANGE", False)


def test_open_command_refused_above_red(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st.level = 18
    st._on_cmd("floodwatch/stations/underpass-01/cmd",
               json.dumps({"id": "c-1", "actuator": "barrier", "value": "OPEN"}).encode())
    topic, ack, qos, retain = fake_mqtt.last("/ack")
    assert ack == {"id": "c-1", "ok": False, "detail": "verrouillage sécurité : niveau au-dessus du seuil rouge"}
    assert st.barrier == "OPEN"  # inchangé par la commande refusée
    assert fake_mqtt.last("/state")[3] is True  # état republié, retenu


def test_commands_and_ack(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    for actuator, value in (("barrier", "CLOSE"), ("light", "ORANGE"), ("siren", "ON"), ("sampling", "WATCH")):
        st._on_cmd("t", json.dumps({"id": actuator, "actuator": actuator, "value": value}).encode())
        assert fake_mqtt.last("/ack")[1] == {"id": actuator, "ok": True}
    assert (st.barrier, st.light, st.siren, st.effective_sampling()) == ("CLOSED", "ORANGE", True, "WATCH")
    st._on_cmd("t", json.dumps({"id": "x", "actuator": "valve", "value": "ON"}).encode())
    assert fake_mqtt.last("/ack")[1]["ok"] is False


def test_retained_config_overrides_thresholds(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st._on_config("t", json.dumps({"criticalCm": 40, "redPct": 90, "unknown": 1}).encode())
    st.level = 35  # 87,5 % de 40 cm : sous le nouveau seuil rouge
    assert not st.local_safety_rule(now=0)
    assert "unknown" not in st.thresholds


def test_connection_publishes_status_td_and_state_retained(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st._on_connected()
    status, td, state = fake_mqtt.last("/status"), fake_mqtt.last("/td"), fake_mqtt.last("/state")
    assert status[:2] == ("floodwatch/stations/underpass-01/status", "online") and status[3]
    assert td[0] == "floodwatch/stations/underpass-01/td" and td[3] is True
    assert validate_thing_description(td[1])["valid"]
    assert state[3] is True


def test_raw_mode_publishes_to_gateway_topic(cfg, fake_mqtt):
    from dataclasses import replace
    st = VirtualStation(BUILTIN_STATIONS["underpass-01"], replace(cfg, raw=True), seed=1, mqtt_service=fake_mqtt)
    st.tick(now=1000)
    assert fake_mqtt.last("/telemetry")[0] == "fw/raw/underpass-01/telemetry"
    assert fake_mqtt.last("/heartbeat")[0] == "floodwatch/stations/underpass-01/heartbeat"


def test_telemetry_carries_echo_diagnostics(cfg, fake_mqtt):
    """Chaque lecture publie le diagnostic de sa salve ; un capteur en panne ne reçoit presque aucun écho."""
    st = make(cfg, fake_mqtt)
    st.tick(now=1000)
    tel = fake_mqtt.last("/telemetry")[1]
    assert tel["sensorOk"] and 3 <= tel["echoOk"] <= 5 and 0 <= tel["echoSpreadCm"] <= 6
    st.scenario, st.sim_t = scenario_for("fault"), 120
    st.tick(now=2000)
    tel = fake_mqtt.last("/telemetry")[1]
    assert not tel["sensorOk"] and tel["levelCm"] == -1 and tel["echoOk"] == 0   # comme le firmware
    assert "distanceCm" not in tel   # la vérité terrain ne quitte jamais le simulateur


def test_storm_scenario_reaches_red_then_recedes(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    peak = 0.0
    for _ in range(int(600 / 0.5)):  # 10 min simulées
        st.step(0.5)
        peak = max(peak, st.pct())
    assert peak >= 85 and st.pct() < peak


def test_scenario_registry_strategy():
    assert set(SCENARIOS) == {"storm", "flash", "drizzle", "calm", "fault", "season"}
    assert scenario_for("fault").sensor_fault(120) and not scenario_for("storm").sensor_fault(120)


def launch(st, name):
    """Envoie la commande de scénario comme le middleware, et renvoie l'acquittement."""
    st._on_cmd("t", json.dumps({"id": "s-1", "actuator": "scenario", "value": name}).encode())
    return st.mqtt.last("/ack")[1]


def test_scenario_command_restarts_the_rain_from_the_beginning(cfg, fake_mqtt):
    info = replace(BUILTIN_STATIONS["wadi-01"], rain_lag_s=40)
    st = VirtualStation(info, cfg, seed=1, mqtt_service=fake_mqtt)
    for _ in range(2000):
        st.step(0.5)
    before = (st.sim_t, st.barrier, st.light, st.siren)
    assert launch(st, "flash") == {"id": "s-1", "ok": True}
    assert st.scenario.name == "flash" and st.scenario_t() == 0
    assert (st.sim_t, st.barrier, st.light, st.siren) == before, "ni l'horloge ni les actionneurs ne changent"
    starts = None
    while starts is None and st.scenario_t() < 300:
        st.step(0.5)
        starts = st.scenario_t() if st.rain > 0 else None
    assert starts == 20 + 40, "retard de pluie de la station gardé"
    for _ in range(200):
        st.step(0.5)
    assert launch(st, "flash")["ok"] and st.scenario_t() == 0, "relancer le même scénario le recommence"


def test_unknown_scenario_is_refused_and_changes_nothing(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st.step(100)
    current = st.scenario
    assert launch(st, "tsunami") == {"id": "s-1", "ok": False, "detail": "scénario inconnu : tsunami"}
    assert st.scenario is current and st.scenario_start == 0


def test_flash_command_turns_upstream_red_in_about_three_minutes(cfg, fake_mqtt):
    """Critère de la tâche AM2 : sans connexion SSH, même après une longue période calme."""
    st = VirtualStation(BUILTIN_STATIONS["upstream-01"], cfg, seed=1, scenario=scenario_for("calm"), mqtt_service=fake_mqtt)
    for _ in range(3600):
        st.step(0.5)
    launch(st, "flash")
    while st.true_pct() < st.thresholds["redPct"] and st.scenario_t() < 600:
        st.step(0.5)
    assert 120 <= st.scenario_t() <= 210


def test_fault_scenario_counts_from_the_command_and_can_be_left(cfg, fake_mqtt):
    st = make(cfg, fake_mqtt)
    st.step(500)
    launch(st, "fault")
    assert st.read_sensor().echo_ok > 0, "la panne commence 60 s après la commande"
    st.step(61)
    assert not st.read_sensor().sensor_ok
    launch(st, "calm")
    assert st.read_sensor().echo_ok > 0, "capteur rétabli"


def test_season_repeats_zone_storms_with_a_fixed_site_response():
    season = scenario_for("season")
    episode = lambda k: [season.rain(k * 900 + t) for t in range(0, 900, 10)]
    assert max(episode(0)) == 0.9 and max(episode(2)) == 1.0 and 0 < max(episode(4)) < 0.5
    assert max(episode(1)) == max(episode(3)) == 0.0, "éclaircies entre les épisodes"
    assert episode(6) == episode(0), "la saison boucle : il pleut encore après le démarrage"
    assert (season.inflow, season.drain) == (8.0, 0.3), "réponse du site fixe : calibrable"
