#include "thermomix_sensor.h"

#ifdef USE_ESP32

#include <cstring>

#include <esp_timer.h>

#include "esphome/core/helpers.h"
#include "esphome/core/log.h"

namespace esphome::rotisseur {

static const char *const TAG = "rotisseur";
static const char *const DRIVER_KEY = "thermomix-sensor";

/// The board's monotonic clock in milliseconds, which every call to the core takes.
static uint64_t now_ms() { return static_cast<uint64_t>(esp_timer_get_time()) / 1000; }

void ThermomixSensor::setup() {
  BLEClientBase::setup();
  this->gateway_ready_ = rotisseur_gateway_init(&this->gateway_, DRIVER_KEY, this->has_configured_address_,
                                                this->configured_address_);
  if (!this->gateway_ready_) {
    ESP_LOGE(TAG, "The core has no driver %s", DRIVER_KEY);
    this->mark_failed();
    return;
  }
  this->set_interval(1000, [this]() { this->tick_(); });
  this->tick_();
}

void ThermomixSensor::dump_config() {
  ESP_LOGCONFIG(TAG, "Rotisseur %s:", DRIVER_KEY);
  if (this->has_configured_address_) {
    uint8_t mac[6];
    for (int i = 0; i < 6; i++)
      mac[i] = static_cast<uint8_t>(this->configured_address_ >> ((5 - i) * 8));
    char address[MAC_ADDRESS_PRETTY_BUFFER_SIZE];
    format_mac_addr_upper(mac, address);
    ESP_LOGCONFIG(TAG, "  Address: %s", address);
  } else {
    ESP_LOGCONFIG(TAG, "  Address: the first probe seen");
  }
  ESP_LOGCONFIG(TAG, "  Dump frames: %s", YESNO(this->dump_frames_));
  LOG_SENSOR("  ", "Core temperature", this->core_temperature_);
  LOG_SENSOR("  ", "Ambient temperature", this->ambient_temperature_);
  LOG_SENSOR("  ", "Target temperature", this->target_temperature_);
  LOG_SENSOR("  ", "Remaining time", this->remaining_time_);
  LOG_TEXT_SENSOR("  ", "Cook state", this->cook_state_);
  LOG_TEXT_SENSOR("  ", "Link state", this->link_state_);
  LOG_TEXT_SENSOR("  ", "Incomplete data", this->incomplete_data_);
  LOG_SENSOR("  ", "Estimate", this->estimate_);
  LOG_SENSOR("  ", "Elapsed cooking time", this->elapsed_cooking_time_);
  LOG_SENSOR("  ", "Probe battery", this->probe_battery_);
  LOG_SENSOR("  ", "Probe signal", this->probe_signal_);
  LOG_SENSOR("  ", "Link signal", this->link_signal_);
  LOG_TEXT_SENSOR("  ", "Driver", this->driver_);
}

bool ThermomixSensor::parse_device(const espbt::ESPBTDevice &device) {
  if (!this->gateway_ready_)
    return false;
  const auto &scan = device.get_scan_result();
  if (scan.adv_data_len == 0)
    return false;
  // The advertising packet alone: the scan response follows it in the same buffer.
  RotisseurAction action =
      rotisseur_gateway_on_advertising_data(&this->gateway_, device.address_uint64(), scan.ble_adv, scan.adv_data_len);
  if (action.kind != ROTISSEUR_ACTION_KIND_CONNECT)
    return false;
  if (this->state() != espbt::ClientState::IDLE || this->gattc_if_ == ESP_GATT_IF_NONE) {
    // Not able to connect now: the core goes back to waiting for the next advertisement.
    rotisseur_gateway_on_disconnected(&this->gateway_, now_ms());
    return false;
  }
  this->link_active_ = true;
  this->step_pending_ = false;
  this->steps_done_ = false;
  this->subscription_count_ = 0;
  this->set_state(espbt::ClientState::DISCOVERED);
  this->set_address(action.address);
  this->remote_addr_type_ = device.get_address_type();
  return true;
}

void ThermomixSensor::set_state(espbt::ClientState state) {
  BLEClientBase::set_state(state);
  // Every end of a connection passes through idle: a failed attempt, a close, a timeout or the
  // Bluetooth stack going down.
  if (state == espbt::ClientState::IDLE && this->link_active_) {
    this->link_active_ = false;
    this->step_pending_ = false;
    this->subscription_count_ = 0;
    rotisseur_gateway_on_disconnected(&this->gateway_, now_ms());
  }
}

bool ThermomixSensor::gattc_event_handler(esp_gattc_cb_event_t event, esp_gatt_if_t gattc_if,
                                          esp_ble_gattc_cb_param_t *param) {
  if (!BLEClientBase::gattc_event_handler(event, gattc_if, param))
    return false;
  if (!this->link_active_)
    return true;

  switch (event) {
    case ESP_GATTC_SEARCH_CMPL_EVT:
      rotisseur_gateway_on_connected(&this->gateway_, now_ms());
      this->run_next_step_();
      break;
    case ESP_GATTC_READ_CHAR_EVT:
      if (param->read.status == ESP_GATT_OK) {
        this->on_value_(param->read.handle, param->read.value, param->read.value_len);
      } else {
        ESP_LOGW(TAG, "Read of handle 0x%04x failed: %d", param->read.handle, param->read.status);
      }
      this->step_pending_ = false;
      this->run_next_step_();
      break;
    case ESP_GATTC_REG_FOR_NOTIFY_EVT:
      if (param->reg_for_notify.status != ESP_GATT_OK)
        ESP_LOGW(TAG, "Subscription to handle 0x%04x failed: %d", param->reg_for_notify.handle,
                 param->reg_for_notify.status);
      this->step_pending_ = false;
      this->run_next_step_();
      break;
    case ESP_GATTC_NOTIFY_EVT:
      this->on_value_(param->notify.handle, param->notify.value, param->notify.value_len);
      break;
    default:
      break;
  }
  return true;
}

void ThermomixSensor::gap_event_handler(esp_gap_ble_cb_event_t event, esp_ble_gap_cb_param_t *param) {
  BLEClientBase::gap_event_handler(event, param);
  // The answer to the signal reading `tick_` asked for: every client hears it, for any connection.
  if (event != ESP_GAP_BLE_READ_RSSI_COMPLETE_EVT || !this->link_active_ ||
      !this->check_addr(param->read_rssi_cmpl.remote_addr))
    return;
  if (param->read_rssi_cmpl.status == ESP_BT_STATUS_SUCCESS)
    rotisseur_gateway_on_signal(&this->gateway_, param->read_rssi_cmpl.rssi);
}

void ThermomixSensor::run_next_step_() {
  RotisseurStep step;
  while (!this->step_pending_ && !this->steps_done_) {
    if (!rotisseur_gateway_next_step(&this->gateway_, &step)) {
      this->steps_done_ = true;
      break;
    }
    auto *characteristic = this->get_characteristic(espbt::ESPBTUUID::from_raw(step.service),
                                                    espbt::ESPBTUUID::from_raw(step.characteristic));
    if (characteristic == nullptr) {
      ESP_LOGW(TAG, "A characteristic the driver needs is missing; skipped");
      continue;
    }
    if (this->subscription_count_ == MAX_STEPS) {
      ESP_LOGW(TAG, "More steps than this component holds; the rest are skipped");
      this->steps_done_ = true;
      break;
    }
    Subscription &entry = this->subscriptions_[this->subscription_count_++];
    entry.handle = characteristic->handle;
    std::memcpy(entry.characteristic, step.characteristic, sizeof(entry.characteristic));

    esp_err_t err;
    if (step.kind == ROTISSEUR_STEP_KIND_READ) {
      err = esp_ble_gattc_read_char(this->gattc_if_, this->conn_id_, characteristic->handle, ESP_GATT_AUTH_REQ_NONE);
    } else {
      err = this->register_for_notify(characteristic->handle);
    }
    if (err == ESP_OK) {
      this->step_pending_ = true;
    } else {
      ESP_LOGW(TAG, "Step on handle 0x%04x failed: %s", characteristic->handle, esp_err_to_name(err));
    }
  }
  // The handles are known: the GATT database can go, once the subscriptions are registered.
  if (this->steps_done_ && !this->notify_registration_pending() && !this->services_.empty())
    this->release_services();
}

void ThermomixSensor::on_value_(uint16_t handle, const uint8_t *data, size_t length) {
  for (size_t i = 0; i < this->subscription_count_; i++) {
    if (this->subscriptions_[i].handle != handle)
      continue;
    if (this->dump_frames_) {
      // The characteristic by the first 8 digits of its UUID, as docs/PROTOCOL.md names it; the
      // array holds the least significant byte first.
      const uint8_t *uuid = this->subscriptions_[i].characteristic;
      ESP_LOGD_HEX(TAG, data, length, MAX_LOGGED_FRAME, "Frame from %02x%02x%02x%02x, %u bytes: %s", uuid[15],
                   uuid[14], uuid[13], uuid[12], static_cast<unsigned>(length));
    }
    RotisseurFrameStatus status =
        rotisseur_gateway_on_frame(&this->gateway_, &this->subscriptions_[i].characteristic, data, length, now_ms());
    if (status == ROTISSEUR_FRAME_STATUS_WRONG_LENGTH) {
      ESP_LOGW(TAG, "Frame on handle 0x%04x dropped: wrong length %u", handle, static_cast<unsigned>(length));
    } else if (status == ROTISSEUR_FRAME_STATUS_BAD_CHECKSUM) {
      ESP_LOGW(TAG, "Frame on handle 0x%04x dropped: bad checksum", handle);
    }
    return;
  }
}

void ThermomixSensor::tick_() {
  const uint64_t now = now_ms();
  RotisseurAction action = rotisseur_gateway_poll(&this->gateway_, now);
  if (action.kind == ROTISSEUR_ACTION_KIND_DROP) {
    ESP_LOGI(TAG, "The probe went silent: disconnecting");
    this->disconnect();
  }
  // The gateway's own link to the device the probe joins: its answer comes as a GAP event.
  if (this->link_active_ && rotisseur_gateway_signal_due(&this->gateway_, now)) {
    esp_err_t err = esp_ble_gap_read_rssi(this->get_remote_bda());
    if (err != ESP_OK)
      ESP_LOGW(TAG, "Signal reading failed: %s", esp_err_to_name(err));
  }
  RotisseurEntities entities;
  rotisseur_gateway_publish(&this->gateway_, now, &entities);
  this->publish_(entities);
}

void ThermomixSensor::publish_(const RotisseurEntities &entities) {
  const uint16_t changed = entities.changed;
  // A NaN number publishes as unknown.
  if ((changed & ROTISSEUR_CHANGED_CORE_TEMPERATURE) && this->core_temperature_ != nullptr)
    this->core_temperature_->publish_state(entities.core_celsius);
  if ((changed & ROTISSEUR_CHANGED_AMBIENT_TEMPERATURE) && this->ambient_temperature_ != nullptr)
    this->ambient_temperature_->publish_state(entities.ambient_celsius);
  if ((changed & ROTISSEUR_CHANGED_TARGET_TEMPERATURE) && this->target_temperature_ != nullptr)
    this->target_temperature_->publish_state(entities.target_celsius);
  if ((changed & ROTISSEUR_CHANGED_REMAINING_TIME) && this->remaining_time_ != nullptr)
    this->remaining_time_->publish_state(entities.remaining_minutes);
  if ((changed & ROTISSEUR_CHANGED_ESTIMATE) && this->estimate_ != nullptr)
    this->estimate_->publish_state(entities.estimate_seconds);
  if ((changed & ROTISSEUR_CHANGED_ELAPSED_COOKING_TIME) && this->elapsed_cooking_time_ != nullptr)
    this->elapsed_cooking_time_->publish_state(entities.elapsed_cooking_seconds);
  // A text entity cannot go back to having no state: "unknown" is the state Home Assistant reads
  // as unknown.
  if ((changed & ROTISSEUR_CHANGED_COOK_STATE) && this->cook_state_ != nullptr)
    this->cook_state_->publish_state(entities.cook_state != nullptr ? entities.cook_state : "unknown");
  if ((changed & ROTISSEUR_CHANGED_LINK_STATE) && this->link_state_ != nullptr)
    this->link_state_->publish_state(entities.link_state);
  // Changes when frames of one content keep being dropped, and when they arrive whole again.
  if (changed & ROTISSEUR_CHANGED_INCOMPLETE_DATA) {
    ESP_LOGI(TAG, "Incomplete data: %s", entities.incomplete_data);
    if (this->incomplete_data_ != nullptr)
      this->incomplete_data_->publish_state(entities.incomplete_data);
  }
  if ((changed & ROTISSEUR_CHANGED_PROBE_BATTERY) && this->probe_battery_ != nullptr)
    this->probe_battery_->publish_state(entities.probe_battery_percent);
  if ((changed & ROTISSEUR_CHANGED_PROBE_SIGNAL) && this->probe_signal_ != nullptr)
    this->probe_signal_->publish_state(entities.probe_signal_dbm);
  if ((changed & ROTISSEUR_CHANGED_LINK_SIGNAL) && this->link_signal_ != nullptr)
    this->link_signal_->publish_state(entities.link_signal_dbm);
  // Published once, at the first call: the driver does not change while the gateway runs.
  if ((changed & ROTISSEUR_CHANGED_DRIVER) && entities.driver != nullptr && this->driver_ != nullptr)
    this->driver_->publish_state(entities.driver);
}

}  // namespace esphome::rotisseur

#endif  // USE_ESP32
