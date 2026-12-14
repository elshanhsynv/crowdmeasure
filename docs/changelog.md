# Changelog

## 0.1.0 Unreleased

- The public IP lookup now runs only on Wi-Fi. On mobile data it is skipped for every operator, the target MNO included (before, it ran on the target MNO's mobile data). `ip` fields are null when skipped. No fields changed.

- The performance probe now honours `performanceProbe.timeoutMs` (before, it was ignored): the HTTP probes together take at most that long, and probes that cannot start in time count as failed. The TCP-connect samples have their own 8-second limit (3 s per connect, before 5 s each). Cancelling a measurement now stops the call or connect in flight instead of letting it run for up to about 3 minutes. No fields changed.
- `connectMs` is now the TCP connect only, ending where the TLS handshake starts; before, it included the handshake (OkHttp reports the connection as finished after TLS) and could start from the wrong attempt when OkHttp raced IPv4 and IPv6. Values are lower than before by about `tlsMs`.
- Probes now send `Range: bytes=0-0`, so servers that support ranges send one byte (`206`) instead of the whole page. This cuts the probe's data use and keeps the connection reusable between probes, so `httpLatency*` and `jitterMs` on such servers are lower and steadier than before.
- HTTP answers `429` and `5xx` now count as failed probes and are left out of the latency figures; `httpStatus` is the first status received, including such answers. DNS, connect and TLS times are kept from those answers too.
- The TCP-connect samples now go to the address the HTTP probes connected to, so both describe the same server. When DNS fails, the `ping*` values are null instead of `pingPacketLossPct` 100, and the loss percentage counts only attempted connects.

- The public IP lookup's 5-second limit is now enforced for both requests together; before, a slow lookup could hold the measurement for up to about 40 seconds. Redirects are no longer followed, so a captive portal counts as a failed lookup, and the fallback is now `api.ipify.org` (IPv4, like `ipinfo.io`) so `publicIp` is always IPv4. `ispName` keeps the whole name when the `org` value has no `AS` number. No fields changed.
- Wi-Fi and cell are now read right after the transport check, with the public IP lookup running alongside them, instead of after the lookup.
- The network snapshot, the IP lookup and the performance probe now all use the network chosen at measurement start. The HTTP client is bound to it on every host (before, only with an MNO or roaming restriction), so a network switch makes the probe fail instead of measuring another network under the first network's label.
- `metered` is now `false` on networks Android reports temporarily unmetered (API 30+, e.g. some 5G plans).
- If the network was not yet validated, `validatedInternet` and `captivePortal` are read again after the Wi-Fi, cell and IP reads.
- A failure while reading network capabilities, cell info, the public IP or data usage no longer fails the whole measurement.
- Data usage is read at the start of the network snapshot, before the public IP lookup, so the lookup's and the probe's traffic both fall into the next measurement's delta.

- Wi-Fi SSID and BSSID are now read on Android 12+ through a network callback that may include location info; before, the redacted capability read always failed and the deprecated getter was used instead. No fields changed.
- Wi-Fi RSSI −127, link speeds −1/0 and empty SSIDs are now stored as null instead of as readings, and `wifi` is null when Wi-Fi dropped before it was read instead of an object of placeholders.
- Wi-Fi channel width is taken from a cached scan only when it was seen on the connected frequency, and 80+80 MHz is reported as `160` instead of `80`.
- `WifiStandard` without an OS-reported standard is now only a lower bound proven by band and width (else `UNKNOWN`); the OS's 802.11a/b/g answer is `UNKNOWN` instead of being guessed as `WIFI_4`/`WIFI_5`.
- A failure while reading Wi-Fi no longer fails the whole measurement.

- Cell readings are refreshed from the modem when the cached serving cell is over a minute old, even if a neighbour is fresh, and neighbours over a minute old are no longer reported next to a fresh serving cell.
- Neighbours are ranked by Android's per-technology 0–4 level before dBm, so 2G/3G RSSI no longer outranks stronger LTE/NR cells.
- Cell snapshots now fill `subscriptionId` when the cells surely belong to the measured SIM.
- During a call on Android 12+, call samples measure the SIM in the call instead of the data SIM.
- `CarrierInfo.mcc`/`mnc` are now null when the SIM is not registered, instead of falling back to the SIM's home network.
- Without READ_PHONE_STATE, `nrState` is derived from the registered cells instead of always being `none`.
- `nrState` now reports 5G NSA from Android's status-bar network label (`TelephonyDisplayInfo`, API 30+), which no caller supplied before; previously NSA was seen only when a device listed the NR cell as registered. No fields changed.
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
