# Ping Collector

Measures TCP-connect latency to the endpoint.

This is not ICMP ping. Android apps usually cannot rely on raw ICMP, so the SDK opens up to 5 short TCP connections and times each one until the TCP handshake completes. It connects to the address the HTTP probes used, or, if none of them connected, to the first address DNS returns.

Each connect waits at most 3 seconds and all of them together at most 8 seconds; connects that cannot start in time are not attempted.

The values are stored in `PerformanceInfo` as:

- `pingAvgMs`, `pingMinMs`, `pingMaxMs`
- `pingJitterMs`: mean absolute difference between consecutive successful connects
- `pingPacketLossPct`: percentage of attempted connects that failed. This is not packet loss: a lost SYN is retransmitted by the OS and shows up as a slower sample (about 1 s more), not as a failure. Null when nothing was attempted, for example when DNS failed.

Successful sample:

```json
{
  "pingAvgMs": 38,
  "pingMinMs": 31,
  "pingMaxMs": 52,
  "pingJitterMs": 8,
  "pingPacketLossPct": 0.0
}
```
