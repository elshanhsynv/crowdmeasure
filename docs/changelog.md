# Changelog

## 0.1.0 Unreleased

- Cell snapshots now detect 5G NSA from Android's status-bar network label (`TelephonyDisplayInfo`, API 30+), which no caller supplied before, and store it as `CellInfo.displayOverrideNetworkType`.
- Cells serving alongside the primary (the 5G NSA NR leg and carrier-aggregation secondary cells) are now kept in `CellInfo.secondaryServing` instead of being dropped, and every snapshot records the modem's `connectionStatus`.
- Measurement and call export files are now deleted one hour after they are created, on the next export, retention pruning, or call start, instead of staying in the cache until `deleteAll`.
- `CrowdMeasureConfig.defaultEndpointUrl` is now required and `CrowdMeasureSdk.create` no longer has a default config, so every host chooses its own probe server instead of sending probe traffic to a built-in one.
- Call sampling no longer falls back to in-process sampling when Android refuses the location foreground service; the call is skipped and the foreground-service failure is reported as the last missed start.
- Measurement-upload and call-upload installation IDs are now stored in `noBackupFilesDir` and never backed up or transferred. Existing IDs are moved there on first use and keep their value.
- `CrowdMeasureSdk.create` logs a warning when the host allows backup; see the backup section of [Data Storage](data-storage.md) for the files to exclude.
- Creating the core SDK or installing call sampling more than once in a process no longer crashes with "multiple DataStores active for the same file".
- Added optional `requireNotRoaming` capture policy. It blocks new manual, background, and call capture while the default data subscription is roaming.
- Added an opt-in default-data-SIM home-MCC+MNC gate for manual, background, and call capture. The CrowdMeasure app currently uses placeholder `A`; normal SDK hosts remain unrestricted.
- Added per-sample data-usage snapshots to call sampling and moved stable carrier/SIM metadata to call sessions.
- Added optional location snapshots to cellular and generic VoIP call samples without changing existing database schemas.
- Adopted permanent namespace `com.crowdmeasure.sdk` and Maven group `com.crowdmeasure`.
- Split provider contracts, WorkManager runtimes, and Firestore measurement/call implementations into dependency-minimal artifacts.
- Removed WorkManager and the battery-optimization permission from local call sampling.
- Added independent call-upload controls and partial measurement/call upload outcomes.
- Replaced SDK-global Timber installation with a no-op-by-default host logger.
- Added configurable collector and probe policies and removed unused throughput configuration.
- Public IP collection now stores the raw public IP again while preserving the serialized `publicIp` field name.
- Added Maven Local publication, sample-host Maven switching, dependency checks, and aggregate `sdkCheck`.
- Added core manual measurement, storage, settings, requirements, export, deletion, and retention APIs.
- Added optional WorkManager-based background collection and retention cleanup.
- Added typed background settings/status/results and namespaced unique work.
- Migrated the CrowdMeasure app and sample host to the shared SDK engine.
- Added root SDK documentation.
- Added backend-neutral measurement upload queue, status, and WorkManager scheduling.
- Added optional Firestore measurement uploader while preserving the existing document contract.
- Migrated the CrowdMeasure app's measurement uploads to the SDK.
- Added optional cellular and generic VoIP call sampling, call storage, history, export, deletion, and independent call-upload scheduling.
- Added Firestore call uploads while preserving the existing call/session document contract.
- Migrated the CrowdMeasure app's call runtime to the SDK while preserving and migrating its shared database.
- Moved overview/glossary docs under `docs/`, removed status-prefix headers, and added collector documentation including TCP-connect ping metrics.
- Documented default SDK configuration values and added collector success JSON examples.
- Added custom backend integration guidance for measurement and call uploaders.
