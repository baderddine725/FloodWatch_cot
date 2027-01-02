# =============================================================================
#  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
#  Couche    : simulateur – tests
#  Fichier   : backend/simulator/tests/test_wokwi.py
#  Équipe    : FloodWatch – Auteur : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
#  Créé le   : 2027-01-02          Modifié le : 2027-01-02          Version : 1.0
# =============================================================================
"""Station virtuelle Wokwi : le montage de firmware/diagram.json doit utiliser les mêmes broches
que le firmware (station_config.example.h), sinon la simulation ne prouverait rien."""
import json
import re
from pathlib import Path

import pytest

FIRMWARE = Path(__file__).resolve().parents[3] / "firmware"
DIAGRAM = json.loads((FIRMWARE / "diagram.json").read_text(encoding="utf-8"))
EXAMPLE = (FIRMWARE / "include" / "station_config.example.h").read_text(encoding="utf-8")
WOKWI = (FIRMWARE / "include" / "station_config.wokwi.h").read_text(encoding="utf-8")


def firmware_pin(name):
    return int(re.search(rf"^#define\s+{name}\s+(\d+)", EXAMPLE, re.M).group(1))


def board_pin(part_pin):
    """Broche de l'ESP32 reliée à une patte de composant, en traversant une éventuelle résistance."""
    for a, b, *_ in DIAGRAM["connections"]:
        if part_pin not in (a, b):
            continue
        other = b if a == part_pin else a
        part, pin = other.split(":")
        if part == "esp":
            return pin
        return board_pin(f"{part}:{'2' if pin == '1' else '1'}")
    raise AssertionError(f"{part_pin} n'est relié à rien")


@pytest.mark.parametrize("part_pin, define", [
    ("niveau:TRIG", "PIN_TRIG"),
    ("niveau:ECHO", "PIN_ECHO"),
    ("pluie:SIG", "PIN_RAIN_AO"),
    ("barriere:PWM", "PIN_SERVO"),
    ("ledRouge:A", "PIN_LED_RED"),
    ("ledOrange:A", "PIN_LED_ORANGE"),
    ("ledVerte:A", "PIN_LED_GREEN"),
    ("sirene:2", "PIN_BUZZER"),
])
def test_diagram_uses_the_firmware_pins(part_pin, define):
    assert board_pin(part_pin) == f"D{firmware_pin(define)}"


def test_wokwi_config_changes_only_the_network():
    assert set(re.findall(r"^#define\s+(\w+)", WOKWI, re.M)) == {"WIFI_SSID", "WIFI_PASSWORD", "MQTT_HOST"}


def test_wokwi_runs_the_build_of_the_wokwi_environment():
    toml = (FIRMWARE / "wokwi.toml").read_text(encoding="utf-8")
    assert ".pio/build/wokwi/firmware.bin" in toml
    assert "[env:wokwi]" in (FIRMWARE / "platformio.ini").read_text(encoding="utf-8")
