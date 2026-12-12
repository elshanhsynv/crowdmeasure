# Default Configuration

These are the SDK defaults used when a host does not pass a custom config.

## Core

| Setting | Default |
|---|---|
| `databaseName` | `crowdmeasure_sdk.db` |
| `preferencesName` | `crowdmeasure_sdk_preferences` |
| `defaultEndpointUrl` | none, required (HTTPS probe target) |
| `defaultRetentionDays` | `7` |
| `publicIpPolicy` | `RAW` |
| `logger` | `CrowdMeasureLogger.NONE` |
| `requiredDefaultDataMnoId` | `null` (unrestricted) |
| `requireNotRoaming` | `false` |
| `performanceProbe.attempts` | `8` |
| `performanceProbe.timeoutMs` | `10000` (limit for all HTTP probes together; probes that cannot start in time count as failed. The TCP-connect samples after them have their own 8-second limit.) |

Collector toggles default to enabled: location, Wi-Fi, cellular, public IP, and performance.

Set `requiredDefaultDataMnoId` to a home MCC+MNC such as `40001` to limit new capture to that default data SIM. `A` is only a project placeholder and must be replaced by a numeric MCC+MNC before release. Set the value back to `null` to remove the check.

Set `requireNotRoaming` to `true` to block new capture while the default data SIM is roaming. This is independent of the MNO check and can be enabled on its own.

## Background

| Setting | Default |
|---|---|
| `preferencesName` | `crowdmeasure_sdk_background` |
| `defaultEnabled` | `true` |
| `defaultIntervalMinutes` | `60` |
| `defaultWifiOnly` | `false` |
| Minimum interval | `20` minutes |
| Maximum interval | `10080` minutes, or 7 days |

Installing background support schedules nothing. Because the persisted setting defaults to enabled, `reschedule()` and `enqueueRunNow()` start collection without a prior `enable()`. Call `disable()` first if collection must wait for consent.

## Measurement Uploads

| Setting | Default |
|---|---|
| `preferencesName` | `crowdmeasure_sdk_upload` |
| `defaultBatchSize` | `50` |
| `defaultIntervalMinutes` | `60` |
| `defaultWifiOnly` | `false` |
| `defaultMeasurementUploadEnabled` | `true` |
| Minimum interval | `20` minutes |
| Maximum interval | `10080` minutes, or 7 days |

Installing upload support schedules nothing. Because the persisted setting defaults to enabled, `reschedule()`, `uploadNow()`, and `enqueueUploadNow()` upload without a prior `enable()`. Call `disable()` first if uploads must wait for consent.

## Calls

| Setting | Default |
|---|---|
| `databaseName` | `crowdmeasure_calls.db` |
| `preferencesName` | `crowdmeasure_sdk_calls` |
| `notificationIconResId` | Required from host |
| `notificationChannelName` | `Call cell sampling` |
| `notificationTitle` | `Measuring signal quality` |
| `notificationText` | `Collecting network stats during this call.` |
| `sampleIntervalSeconds` | `5` |
| `retentionDays` | `7` |
| `cellularEnabled` | `true` |
| `voipEnabled` | `true` |

Installing calls support starts nothing. Hosts call `activateEnabledFeatures()` to restore enabled features.

## Call Uploads

| Setting | Default |
|---|---|
| `preferencesName` | `crowdmeasure_sdk_calls_upload` |
| `defaultBatchSize` | `50` |
| `defaultIntervalMinutes` | `60` |
| `defaultWifiOnly` | `true` |
| `enabled` | `false` |

Call uploads are independent from measurement uploads.

## Firestore

Firestore modules do not create Firebase. The host passes an existing `FirebaseFirestore` instance. Measurement uploads use the `measurements` collection; call uploads use `calls/{sessionId}/samples`.
