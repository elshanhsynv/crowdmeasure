# Location Collector

Adds best-effort location when the host app has granted location permission and location services are enabled.

The collector prefers quick existing/fused location data and falls back to a short active request only when needed. If location is unavailable, the measurement continues with location fields missing.

How a fix is chosen:

1. A cached fix (fused last location, or the platform network, GPS or passive last-known fix) at most 2 minutes old is used as is.
2. Otherwise a new fix is requested: fused current location, then one platform network update, then one fused update. With `ACCESS_FINE_LOCATION` these ask for high accuracy (GPS); with coarse permission only, for balanced accuracy. A fused "current" fix may come from cache only if it is at most 30 seconds old.
3. If no new fix arrives, location is left empty. A cached fix older than 2 minutes is never used, because the stored location carries no age and would look current.

The whole lookup takes at most 12 seconds and runs alongside the network and cellular collectors, so the location and the cell reading describe the same moment. Location callbacks run on an SDK background thread, not the main thread.

During a call, the calls module keeps one continuous location request open for the whole call (`sdk.locationTracking`), with updates every 5 to 15 seconds depending on the sample interval. Each sample uses the newest fix that is at most 30 seconds old, waiting up to 5 seconds for one (for example while GPS starts); otherwise the sample has no location. The request stops when the call ends.

Fixes are never stored if they come from a mock location provider, have no horizontal accuracy, or have invalid coordinates (out of range or exactly 0, 0).

The SDK declares permissions where needed but never requests them. The host app owns permission UI and consent.

Successful sample:

```json
{
  "lat": 40.4093,
  "lon": 49.8671,
  "accuracyMeters": 18.5
}
```
