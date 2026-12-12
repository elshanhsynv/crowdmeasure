# Permissions

The SDK manifest declares network state, Wi-Fi state, coarse and fine location, and phone-state permissions used by measurement collectors. The SDK never requests permissions or launches permission UI.

Use `sdk.requirements.evaluateManualMeasurement()` before collection. The host decides how and when to request permissions and how to handle disabled location services.

When `requiredDefaultDataMnoId` is configured, `READ_PHONE_STATE` is also required to verify the default data SIM. If it cannot be read, the SDK fails closed and does not collect new data.

The calls module declares phone-state, fine/background location, notifications, and foreground-location-service permissions. Battery-optimization exemption is a reliability warning, not a start blocker.

Wi-Fi: `evaluateManualMeasurement()` asks only for coarse location when only the Wi-Fi collector needs location, and the measurement runs without fine location. Android hides the SSID and BSSID unless fine location is granted and location is on, and the cached scan used for channel width also needs fine location. Without them those three fields are null while RSSI, frequency, standard and link speeds are still collected. The cellular collector already requires fine location, so with default settings this only affects hosts that turn cellular off.
