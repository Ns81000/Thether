# Verification and limits

Tether 4.0.1 uses synthetic devices in automation. The following checks exercise different parts of the product.

| Check | Evidence and limits |
| --- | --- |
| Relay and clients | A Kotlin client pairs through Miniflare with a Rust simulator. The test reconnects using the rotated credential, checks persisted selection without capture, simulates failure and recovery, verifies one photo across reconnects and rejects the original invitation. A two-session simulated restart verifies acceptance and duplicate rejection. No operating system power action runs. Separate tests cover expiry, replay, malformed requests and denied routes. |
| Android | Compose tests cover interrupted holds, disabled controls, overlapping status and action replies, lock acknowledgements, reboot detection by uptime and accessibility confirmation. Android 11 and 13 emulators test protected views, background disposal and a corrupt pairing record. Optimized first-screen smoke tests use disposable signing material. |
| Windows | Native tests inject an interrupted operation and exercise replacement of a named pipe. The lifecycle harness uses a modified installer for offline provisioning, rollback, upgrade and uninstall on a blank hosted Windows Server VM. No physical camera, lock or power action is triggered. |
| Relay deployment | A separately authorized live test uses one new random Worker, checks a binary exchange and verifies removal after checking its unique binding. |
| Packaging | The export allowlist covers public source, assets, license, tools and tests. Package checks cover relative links, hashes, executable modes, installer contents, nested archives and common credential patterns. |

## V4 checks

The local encrypted integration test covers independent Pulse reply correlation and a 56,000-character file payload. The relay exercises legacy limits and an upgraded burst. These are synthetic messages. Windows-native tests cover an ordered upload, repeated chunk, checksum failure, no overwrite, and rejected paths. The Android render tests use synthetic grants and device state. Migration tests exercise retired permissions, pairing retention and refusal of obsolete control messages. The hosted installer test places a synthetic journal in the private directory and checks removal on upgrade. Real relay upgrades, file pickers, protected desktop transitions and throughput need physical testing.

## Measurements

The signed 2.1.0 APK was 3,826,055 bytes. Over a 603-second simulated outage on Windows Server 2025 the service and helper used 2.18–2.25 MiB private working set and 0.0220% average all-core CPU. The Windows and Android screenshots for 3.0 use synthetic data in Wine and Compose tests. Current build measurements are included in the complete ZIP.

The signed 2.0.0 build was 3,760,234 bytes. Its 603-second Windows Server 2025 simulated outage measured 2.16–2.25 MiB total private working set and 0.0233% average all-core CPU.

The previous 1.0.0 rehearsal measured 2.12–2.22 MiB combined private working set for the Windows service and one helper, with 0.0207% mean all-core CPU over 603 seconds. This used a simulated outage on Windows Server 2025. The earlier unsigned optimized APK was 3,563,565 bytes. Three cold launches per emulator took 1.52–1.66 seconds on Android 11 and 1.73–2.09 seconds on Android 13. First-screen PSS was approximately 23–24.5 MiB. These results are a comparison baseline. The complete ZIP includes measurements from its own build in maintainer/Verification.md.

Connected Windows 11 resource usage, real camera behavior, physical biometrics, pre-login access and power outcomes still need [physical acceptance](Acceptance.md). No independent audit has been performed. Windows binaries are unsigned.
