# Performance Collector

Runs lightweight HTTPS probes (8 by default) against the configured endpoint, one after another on the measured network.

Each probe is a `GET` with `Range: bytes=0-0`, so servers that support ranges answer `206` with one byte instead of the whole page. Redirects are not followed and nothing is cached or compressed.

It records:

- `dnsMs`, `connectMs` (TCP connect only) and `tlsMs` for the first new connection. These are separate phases: `connectMs` ends where the TLS handshake starts.
- `ttfbAvgMs` / `ttfbP95Ms`: request sent to response headers. On a dynamic page this is mostly server time.
- `httpLatencyAvgMs` / `httpLatencyP95Ms`: request start to the first body byte. The first probe opens the connection, so it includes DNS, TCP and TLS; later probes usually reuse it.
- `jitterMs`: mean absolute difference between consecutive successful HTTP samples, including the first one.
- Probe counts, stalls (probes of 1.5 s or more), HTTP status, protocol and an optional server-region header.

A probe fails when the call fails, times out, or the server answers `429` or `5xx` (a refusal, not a network round trip). Other statuses, including redirects and `403`, count as successful round trips. `httpStatus` is the first status received, including refused ones.

The HTTP probes together take at most `performanceProbe.timeoutMs` (10 s by default); probes that cannot start in time count as failed. Cancelling the measurement stops the call in flight.

It then calls the [ping collector](ping.md) against the address the probes connected to and stores TCP-connect latency metrics in `PerformanceInfo`.

The endpoint should be HTTPS, small and stable: a static file or an empty `204` response measures the network, while a dynamic page mostly measures the server.

Successful sample:

```json
{
  "endpointId": "https://probe.example.com/",
  "dnsMs": 18,
  "connectMs": 42,
  "tlsMs": 65,
  "ttfbAvgMs": 51,
  "ttfbP95Ms": 140,
  "httpLatencyAvgMs": 68,
  "httpLatencyP95Ms": 182,
  "jitterMs": 24,
  "pingAvgMs": 38,
  "pingMinMs": 31,
  "pingMaxMs": 52,
  "pingJitterMs": 8,
  "pingPacketLossPct": 0.0,
  "probeFailurePct": 0.0,
  "probesAttempted": 8,
  "probesSucceeded": 8,
  "probesFailed": 0,
  "httpStatus": 206,
  "protocol": "HTTP2"
}
```
