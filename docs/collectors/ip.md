# IP Collector

Adds public network metadata when enabled.

It can resolve the public IP plus ISP/ASN-style metadata using the configured public-IP policy. It runs only on Wi-Fi: on mobile data (any operator), other transports or no network, these fields are null. If the host disables public IP collection, these fields are omitted.

The lookup asks `ipinfo.io` and, if that fails, `api.ipify.org` (address only, no ISP or ASN). Both answer over IPv4, so `publicIp` is an IPv4 address. Both requests share a 5-second budget, run over the measured network, and run only where the SDK may make network requests. Redirects are not followed, so behind a captive portal the lookup fails. Over a VPN the address and ISP are the VPN's.

The current SDK can store raw public IP when configured for that behavior. Hosts should disclose this clearly if uploads or exports are enabled.

Successful sample:

```json
{
  "publicIp": "203.0.113.24",
  "ispName": "Example ISP",
  "asn": 64500
}
```
