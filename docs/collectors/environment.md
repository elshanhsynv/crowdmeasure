# Environment Collector

Builds the environment section of a measurement.

It coordinates location, public IP metadata, diagnostics, and data-usage collection so one measurement has a single environment snapshot. Hosts usually care about the result fields, not this collector directly.

If reading the network (capabilities, Wi-Fi, cell, public IP, data usage) fails, those fields are null and the measurement continues with partial environment data.

Successful sample:

```json
{
  "location": {
    "lat": 40.4093,
    "lon": 49.8671,
    "accuracyMeters": 18.5
  },
  "network": {
    "transport": "WIFI",
    "validatedInternet": true,
    "captivePortal": false,
    "vpn": false,
    "metered": false
  },
  "device": {
    "batteryPct": 82,
    "charging": false,
    "screenOn": true
  }
}
```
