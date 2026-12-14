# Network Collector

Identifies the active network at measurement time.

It reports the transport of the network the measurement runs on (`WIFI`, `CELL`, `OTHER` for Ethernet, USB, Bluetooth or satellite, or `NONE`), plus Android's validation, captive-portal, VPN and metered flags. This is the top-level answer to "what network was the device using?"

- The IP lookup and the performance probe are bound to that same network, so they never move to another network mid-measurement; if it drops, they fail instead.
- Over a VPN, `transport` is the VPN's underlying transport and `vpn` is `true`; the other flags, the public IP and the probe results describe the tunnel.
- `transport` is `NONE` when there is no network, its details cannot be read, or Android blocks this app's network access at that moment (for example Doze or Data Saver in the background).
- Wi-Fi and cell are read right after the transport check; the public IP lookup runs alongside them.
- The public IP is looked up only when `transport` is `WIFI` (a VPN over Wi-Fi included). On mobile data, other transports or no network, `ip` stays empty.
- If the network was not yet validated, `validatedInternet` and `captivePortal` are read once more after those reads, since Android needs a few seconds to validate a network it just joined.
- A failure reading any part leaves that part null; it does not fail the measurement.

Used in manual and background measurements.

Successful sample:

```json
{
  "transport": "WIFI",
  "validatedInternet": true,
  "captivePortal": false,
  "vpn": false,
  "metered": false,
  "wifi": {
    "ssid": "Office WiFi",
    "rssiDbm": -54
  },
  "cell": null
}
```
