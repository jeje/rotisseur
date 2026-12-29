"""Rotisseur: cooking probes monitored from ESPHome, read-only, with the logic in Rotisseur's core.

The component is a thin binding: the core, linked as one prebuilt object per chip, decides when to
connect, what to read and what each entity reads. Release tags carry the objects; in a clone,
`just esphome-build` writes them.
"""

import logging
from pathlib import Path

import esphome.codegen as cg
from esphome.components import esp32, esp32_ble, esp32_ble_client, esp32_ble_tracker
from esphome.components import sensor, text_sensor
from esphome.components.esp32.const import (
    VARIANT_ESP32,
    VARIANT_ESP32C3,
    VARIANT_ESP32C6,
    VARIANT_ESP32S3,
    VARIANT_FRIENDLY,
)
from esphome.components.esp32_ble import BTLoggers
import esphome.config_validation as cv
from esphome.const import (
    CONF_DEVICE_ID,
    CONF_DISABLED_BY_DEFAULT,
    CONF_ID,
    CONF_INTERNAL,
    CONF_MAC_ADDRESS,
    CONF_NAME,
    DEVICE_CLASS_BATTERY,
    DEVICE_CLASS_DURATION,
    DEVICE_CLASS_SIGNAL_STRENGTH,
    DEVICE_CLASS_TEMPERATURE,
    ENTITY_CATEGORY_DIAGNOSTIC,
    ICON_TIMER,
    STATE_CLASS_MEASUREMENT,
    UNIT_CELSIUS,
    UNIT_DECIBEL_MILLIWATT,
    UNIT_MINUTE,
    UNIT_PERCENT,
    UNIT_SECOND,
)
from esphome.core import CORE

_LOGGER = logging.getLogger(__name__)

AUTO_LOAD = ["esp32_ble_client", "sensor", "text_sensor"]
DEPENDENCIES = ["esp32_ble_tracker"]

CONF_THERMOMIX_SENSOR = "thermomix_sensor"
CONF_CORE_TEMPERATURE = "core_temperature"
CONF_AMBIENT_TEMPERATURE = "ambient_temperature"
CONF_TARGET_TEMPERATURE = "target_temperature"
CONF_REMAINING_TIME = "remaining_time"
CONF_COOK_STATE = "cook_state"
CONF_LINK_STATE = "link_state"
CONF_INCOMPLETE_DATA = "incomplete_data"
CONF_ESTIMATE = "estimate"
CONF_ELAPSED_COOKING_TIME = "elapsed_cooking_time"
CONF_PROBE_BATTERY = "probe_battery"
CONF_PROBE_SIGNAL = "probe_signal"
CONF_LINK_SIGNAL = "link_signal"
CONF_DRIVER = "driver"
CONF_DUMP_FRAMES = "dump_frames"

# The Rust target the core is built for, per supported chip. The C6 adds atomics to the C3's
# instruction set, which the core does not use: one RISC-V build serves both.
RUST_TARGETS = {
    VARIANT_ESP32: "xtensa-esp32-none-elf",
    VARIANT_ESP32S3: "xtensa-esp32s3-none-elf",
    VARIANT_ESP32C3: "riscv32imc-unknown-none-elf",
    VARIANT_ESP32C6: "riscv32imc-unknown-none-elf",
}
# Release tags carry the builds here; in a clone, `just esphome-build` writes them.
BUILDS = Path(__file__).parent / "lib"


def core_build(variant):
    return BUILDS / RUST_TARGETS[variant] / "rotisseur_c.o"


rotisseur_ns = cg.esphome_ns.namespace("rotisseur")
ThermomixSensor = rotisseur_ns.class_(
    "ThermomixSensor", esp32_ble_client.BLEClientBase
)


# Hidden until the user enables it in Home Assistant: the entity still reaches the native API and
# the event stream.
_DISABLED_BY_DEFAULT = {cv.Optional(CONF_DISABLED_BY_DEFAULT, default=True): cv.boolean}


def _temperature_schema():
    return sensor.sensor_schema(
        unit_of_measurement=UNIT_CELSIUS,
        accuracy_decimals=1,
        device_class=DEVICE_CLASS_TEMPERATURE,
        state_class=STATE_CLASS_MEASUREMENT,
    )


def _signal_schema():
    return sensor.sensor_schema(
        unit_of_measurement=UNIT_DECIBEL_MILLIWATT,
        accuracy_decimals=0,
        device_class=DEVICE_CLASS_SIGNAL_STRENGTH,
        state_class=STATE_CLASS_MEASUREMENT,
        entity_category=ENTITY_CATEGORY_DIAGNOSTIC,
    ).extend(_DISABLED_BY_DEFAULT)


# One key per entity; the README's entity table lists the same keys, which a test checks.
SENSORS = {
    CONF_CORE_TEMPERATURE: _temperature_schema(),
    CONF_AMBIENT_TEMPERATURE: _temperature_schema(),
    CONF_TARGET_TEMPERATURE: _temperature_schema(),
    CONF_REMAINING_TIME: sensor.sensor_schema(
        unit_of_measurement=UNIT_MINUTE,
        icon=ICON_TIMER,
        accuracy_decimals=0,
        device_class=DEVICE_CLASS_DURATION,
    ),
    # The probe's own estimate, in seconds, before the remaining time's smoothing and rounding:
    # disabled by default, since it would show a second remaining time.
    CONF_ESTIMATE: sensor.sensor_schema(
        unit_of_measurement=UNIT_SECOND,
        accuracy_decimals=0,
        device_class=DEVICE_CLASS_DURATION,
        entity_category=ENTITY_CATEGORY_DIAGNOSTIC,
    ).extend(_DISABLED_BY_DEFAULT),
    # No state class: a duration that restarts with each cook, not a measurement to average.
    CONF_ELAPSED_COOKING_TIME: sensor.sensor_schema(
        unit_of_measurement=UNIT_SECOND,
        accuracy_decimals=0,
        device_class=DEVICE_CLASS_DURATION,
    ),
    CONF_PROBE_BATTERY: sensor.sensor_schema(
        unit_of_measurement=UNIT_PERCENT,
        accuracy_decimals=0,
        device_class=DEVICE_CLASS_BATTERY,
        state_class=STATE_CLASS_MEASUREMENT,
        entity_category=ENTITY_CATEGORY_DIAGNOSTIC,
    ),
    # The probe's signal as the device it joins hears it, and the gateway's own link to that
    # device: disabled by default, as ESPHome's own signal sensors are.
    CONF_PROBE_SIGNAL: _signal_schema(),
    CONF_LINK_SIGNAL: _signal_schema(),
}
TEXT_SENSORS = {
    CONF_COOK_STATE: text_sensor.text_sensor_schema(),
    CONF_LINK_STATE: text_sensor.text_sensor_schema(
        entity_category=ENTITY_CATEGORY_DIAGNOSTIC,
    ),
    CONF_INCOMPLETE_DATA: text_sensor.text_sensor_schema(
        entity_category=ENTITY_CATEGORY_DIAGNOSTIC,
    ),
    # The key of the driver that follows the probe, which tells a client what rules its other
    # entities follow.
    CONF_DRIVER: text_sensor.text_sensor_schema(
        entity_category=ENTITY_CATEGORY_DIAGNOSTIC,
    ),
}

# The standard name of each entity, by which a client of the event stream finds it; the README's
# entity table gives the same names, which a test checks.
NAMES = {
    CONF_CORE_TEMPERATURE: "Core temperature",
    CONF_AMBIENT_TEMPERATURE: "Ambient temperature",
    CONF_TARGET_TEMPERATURE: "Target temperature",
    CONF_REMAINING_TIME: "Remaining time",
    CONF_ESTIMATE: "Estimate",
    CONF_ELAPSED_COOKING_TIME: "Elapsed cooking time",
    CONF_PROBE_BATTERY: "Probe battery",
    CONF_PROBE_SIGNAL: "Probe signal",
    CONF_LINK_SIGNAL: "Link signal",
    CONF_COOK_STATE: "Cook state",
    CONF_LINK_STATE: "Link state",
    CONF_INCOMPLETE_DATA: "Incomplete data",
    CONF_DRIVER: "Driver",
}


def _empty_address_as_none(probe):
    # The package passes its address through a substitution whose default is empty: an empty
    # address is no address, here and in the rule for several probes.
    if isinstance(probe, dict) and CONF_MAC_ADDRESS in probe:
        address = probe[CONF_MAC_ADDRESS]
        if address is None or (isinstance(address, str) and not address.strip()):
            probe = probe.copy()
            del probe[CONF_MAC_ADDRESS]
    return probe


def _device_to_entities(probe):
    # A probe's device goes to each of its entities that names none, before ESPHome validates
    # them: a probe moves to its device in one line, and two probes on two devices keep the
    # standard names, which ESPHome refuses twice on one device.
    if not isinstance(probe, dict) or not probe.get(CONF_DEVICE_ID):
        return probe
    probe = probe.copy()
    for key in NAMES:
        entity = probe.get(key)
        if isinstance(entity, dict) and CONF_DEVICE_ID not in entity:
            probe[key] = {**entity, CONF_DEVICE_ID: probe[CONF_DEVICE_ID]}
    return probe


def _warn_renamed(probe):
    # A client of the event stream finds an entity by its standard name, on the device of its
    # probe's Driver entity: one renamed here, or moved to another device, drops out of the
    # stream, while one renamed in Home Assistant's interface stays in it.
    for key, standard in NAMES.items():
        entity = probe.get(key)
        if not entity or entity.get(CONF_INTERNAL):
            continue
        name = entity.get(CONF_NAME)
        if name != standard:
            _LOGGER.warning(
                "Rotisseur entity '%s' is not named '%s', its standard name: a client of the "
                "event stream will not find it. Rename it in Home Assistant instead",
                name,
                standard,
            )
        elif entity.get(CONF_DEVICE_ID) != probe.get(CONF_DEVICE_ID):
            _LOGGER.warning(
                "Rotisseur entity '%s' is not on its probe's device: a client of the event "
                "stream will not find it",
                name,
            )
    return probe


THERMOMIX_SENSOR_SCHEMA = cv.All(
    _empty_address_as_none,
    _device_to_entities,
    cv.Schema(
        {
            cv.GenerateID(): cv.declare_id(ThermomixSensor),
            cv.Optional(CONF_MAC_ADDRESS): cv.mac_address,
            # The ESPHome device the probe's entities belong to, unless one names its own.
            cv.Optional(CONF_DEVICE_ID): cv.sub_device_id,
            # Off by default, as `dump_frames` is in ESPHome's own frame components: on, the
            # debug log shows each frame the probe sends.
            cv.Optional(CONF_DUMP_FRAMES, default=False): cv.boolean,
            **{cv.Optional(key): schema for key, schema in SENSORS.items()},
            **{cv.Optional(key): schema for key, schema in TEXT_SENSORS.items()},
        }
    )
    .extend(cv.COMPONENT_SCHEMA)
    .extend(esp32_ble_tracker.ESP_BLE_DEVICE_SCHEMA),
    esp32_ble.consume_connection_slots(1, "rotisseur"),
    _warn_renamed,
)


def _one_device_each(probes):
    # A gateway without an address monitors the first probe it hears: two of them would both
    # monitor the same one, and take both of its charger's connections.
    if len(probes) < 2:
        return probes
    if any(CONF_MAC_ADDRESS not in probe for probe in probes):
        raise cv.Invalid("Several probes need a `mac_address` each")
    addresses = [str(probe[CONF_MAC_ADDRESS]) for probe in probes]
    if len(set(addresses)) != len(addresses):
        raise cv.Invalid("Two probes have the same `mac_address`")
    return probes


CONFIG_SCHEMA = cv.Schema(
    {
        cv.Optional(CONF_THERMOMIX_SENSOR, default=[]): cv.All(
            cv.ensure_list(THERMOMIX_SENSOR_SCHEMA), _one_device_each
        ),
    }
)


def _final_validate(config):
    if not CORE.using_toolchain_esp_idf:
        raise cv.Invalid("Rotisseur builds with ESP-IDF only: set `framework: type: esp-idf`")
    variant = esp32.get_esp32_variant()
    if variant not in RUST_TARGETS:
        chips = [VARIANT_FRIENDLY[supported] for supported in RUST_TARGETS]
        raise cv.Invalid(
            f"Rotisseur runs on the {', '.join(chips[:-1])} and {chips[-1]}, "
            f"not on the {VARIANT_FRIENDLY.get(variant, variant)}"
        )
    build = core_build(variant)
    if not build.is_file():
        raise cv.Invalid(
            f"Rotisseur's core for the {VARIANT_FRIENDLY[variant]} is missing at {build}: "
            "only release tags (`esphome-<number>`) carry the builds, not `main` or a branch. "
            "Import the package from a release tag, or run `just esphome-build` in a clone"
        )
    return config


FINAL_VALIDATE_SCHEMA = _final_validate

# The object joins the sources of ESPHome's component library, which the chip's own toolchain
# archives: CMake takes an object as a source it does not compile.
LINK_CMAKE = """
target_sources(${{COMPONENT_LIB}} PRIVATE "{object}")
"""


async def to_code(config):
    probes = config[CONF_THERMOMIX_SENSOR]
    if not probes:
        return
    esp32_ble.register_bt_logger(BTLoggers.GATT)
    cg.add_define("USE_ESP32_BLE_UUID")
    build = core_build(esp32.get_esp32_variant())
    esp32.add_src_cmake(LINK_CMAKE.format(object=build.resolve().as_posix()))

    for probe in probes:
        var = cg.new_Pvariable(probe[CONF_ID])
        await cg.register_component(var, probe)
        await esp32_ble_tracker.register_client(var, probe)
        if CONF_MAC_ADDRESS in probe:
            cg.add(var.set_configured_address(probe[CONF_MAC_ADDRESS].as_hex))
        if probe[CONF_DUMP_FRAMES]:
            cg.add(var.set_dump_frames(True))
        for key in SENSORS:
            if key in probe:
                entity = await sensor.new_sensor(probe[key])
                cg.add(getattr(var, f"set_{key}_sensor")(entity))
        for key in TEXT_SENSORS:
            if key in probe:
                entity = await text_sensor.new_text_sensor(probe[key])
                cg.add(getattr(var, f"set_{key}_text_sensor")(entity))
