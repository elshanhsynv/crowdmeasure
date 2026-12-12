# Wi-Fi Collector

Adds Wi-Fi link details when the active connection is Wi-Fi.

Fields: raw BSSID (in `bssidHash`, not hashed despite the name), SSID, Wi-Fi standard, frequency, channel width, RSSI, link speed, and transmit/receive link speeds. See [measurement schema](../api-reference/measurement-schema.md#environmentnetworkwifi) for the exact meaning of each.

- On Android 12+ the details come from a network callback that is allowed to see SSID and BSSID; earlier versions use `WifiManager.getConnectionInfo()`.
- SSID and BSSID need fine location and location turned on; otherwise they are null. Channel width also needs fine location and a cached scan of the connected AP on the same frequency.
- Android's placeholder values (`<unknown ssid>`, `02:00:00:00:00:00`, RSSI −127, link speed −1) are stored as null, never as readings.
- `wifi` is null when Wi-Fi dropped between the transport check and the read, or when reading it failed; a Wi-Fi failure never fails the measurement.

Successful sample:

```json
{
  "bssidHash": "a4:2b:b0:c1:7e:19",
  "ssid": "Office WiFi",
  "standard": "WIFI_6",
  "frequencyMhz": 5180,
  "channelWidthMhz": 80,
  "rssiDbm": -54,
  "linkSpeedMbps": 866,
  "txLinkSpeedMbps": 780,
  "rxLinkSpeedMbps": 866
}
```
