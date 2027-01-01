#pragma once

#ifdef USE_ESP32

#include <cstddef>
#include <cstdint>

#include "esphome/components/esp32_ble_client/ble_client_base.h"
#include "esphome/components/sensor/sensor.h"
#include "esphome/components/text_sensor/text_sensor.h"
#include "esphome/core/component.h"

#include "rotisseur.h"

namespace esphome::rotisseur {

namespace espbt = esphome::esp32_ble_tracker;

static_assert(sizeof(RotisseurGateway) == ROTISSEUR_GATEWAY_SIZE, "the header and the library disagree");
static_assert(alignof(RotisseurGateway) == ROTISSEUR_GATEWAY_ALIGN, "the header and the library disagree");

/// One Thermomix Sensor, monitored read-only. Rotisseur's core decides when to connect, what to
/// read and what each entity reads; this class only carries Bluetooth events to it and its
/// answers back to ESP-IDF and to the entities.
class ThermomixSensor : public esp32_ble_client::BLEClientBase {
 public:
  void setup() override;
  void dump_config() override;

  bool parse_device(const espbt::ESPBTDevice &device) override;
  bool gattc_event_handler(esp_gattc_cb_event_t event, esp_gatt_if_t gattc_if,
                           esp_ble_gattc_cb_param_t *param) override;
  void gap_event_handler(esp_gap_ble_cb_event_t event, esp_ble_gap_cb_param_t *param) override;
  void set_state(espbt::ClientState state) override;

  /// Monitors only the probe at `address`, as the configuration's `mac_address` gives it.
  void set_configured_address(uint64_t address) {
    this->has_configured_address_ = true;
    this->configured_address_ = address;
  }
  /// Logs each frame the probe sends, at the debug level, as the configuration's `dump_frames`
  /// asks.
  void set_dump_frames(bool dump_frames) { this->dump_frames_ = dump_frames; }

  void set_core_temperature_sensor(sensor::Sensor *entity) { this->core_temperature_ = entity; }
  void set_ambient_temperature_sensor(sensor::Sensor *entity) { this->ambient_temperature_ = entity; }
  void set_target_temperature_sensor(sensor::Sensor *entity) { this->target_temperature_ = entity; }
  void set_remaining_time_sensor(sensor::Sensor *entity) { this->remaining_time_ = entity; }
  void set_cook_state_text_sensor(text_sensor::TextSensor *entity) { this->cook_state_ = entity; }
  void set_link_state_text_sensor(text_sensor::TextSensor *entity) { this->link_state_ = entity; }
  void set_incomplete_data_text_sensor(text_sensor::TextSensor *entity) { this->incomplete_data_ = entity; }
  void set_estimate_sensor(sensor::Sensor *entity) { this->estimate_ = entity; }
  void set_elapsed_cooking_time_sensor(sensor::Sensor *entity) { this->elapsed_cooking_time_ = entity; }
  void set_probe_battery_sensor(sensor::Sensor *entity) { this->probe_battery_ = entity; }
  void set_probe_signal_sensor(sensor::Sensor *entity) { this->probe_signal_ = entity; }
  void set_link_signal_sensor(sensor::Sensor *entity) { this->link_signal_ = entity; }
  void set_driver_text_sensor(text_sensor::TextSensor *entity) { this->driver_ = entity; }

 protected:
  /// The most characteristics a driver reads or subscribes to over one connection.
  static constexpr size_t MAX_STEPS = 8;
  /// The most bytes of a frame the debug log shows: about twice the longest frame the driver
  /// expects, 31 bytes, so that a longer frame still shows whole.
  static constexpr size_t MAX_LOGGED_FRAME = 64;

  struct Subscription {
    uint16_t handle;
    uint8_t characteristic[16];
  };

  /// Asks the core for its next step and starts it; releases the services once none is left.
  void run_next_step_();
  /// Passes a value received on `handle` to the core.
  void on_value_(uint16_t handle, const uint8_t *data, size_t length);
  /// Asks the core what to do and what to publish; runs once a second.
  void tick_();
  void publish_(const RotisseurEntities &entities);

  RotisseurGateway gateway_{};
  bool gateway_ready_{false};
  bool has_configured_address_{false};
  uint64_t configured_address_{0};
  bool dump_frames_{false};
  /// True from the core's connect action until the connection is back to idle.
  bool link_active_{false};
  /// True while a step waits for its read or its subscription to complete.
  bool step_pending_{false};
  bool steps_done_{false};

  Subscription subscriptions_[MAX_STEPS]{};
  size_t subscription_count_{0};

  sensor::Sensor *core_temperature_{nullptr};
  sensor::Sensor *ambient_temperature_{nullptr};
  sensor::Sensor *target_temperature_{nullptr};
  sensor::Sensor *remaining_time_{nullptr};
  text_sensor::TextSensor *cook_state_{nullptr};
  text_sensor::TextSensor *link_state_{nullptr};
  text_sensor::TextSensor *incomplete_data_{nullptr};
  sensor::Sensor *estimate_{nullptr};
  sensor::Sensor *elapsed_cooking_time_{nullptr};
  sensor::Sensor *probe_battery_{nullptr};
  sensor::Sensor *probe_signal_{nullptr};
  sensor::Sensor *link_signal_{nullptr};
  text_sensor::TextSensor *driver_{nullptr};
};

}  // namespace esphome::rotisseur

#endif  // USE_ESP32
