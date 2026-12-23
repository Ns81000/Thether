# Build Tether 2.1.0

```mermaid
flowchart LR
  A[Android foreground app] -->|Outbound WSS| R[Worker and hibernating Durable Object]
  S[Windows automatic service] -->|Outbound WSS| R
  S <-->|Local authenticated named pipe| H[Owner desktop helper]
  H --> C[Windows camera and local banner]
  M[Elevated management] -->|Consent and pairing| S
```

Noise protects the phone-to-service exchange through the relay. Setup deploys the embedded Worker once. The Worker stores connection attachments and routes bounded binary frames. It has no command store. The helper uses Windows MediaCapture and Windows Imaging for a single JPEG, quality 0.8, maximum 1280 × 720 and 1,000,000 bytes. Actual size depends on the scene. See [trust boundaries](Security.md).

## Clean build

Use Node 24 with npm, current stable Rust, JDK 21 and Android SDK platform 36 with build tools 35 and 36. Set JAVA_HOME and ANDROID_HOME. Accept SDK licenses. Linux needs pkg-config and OpenSSL development headers. Windows needs Visual Studio x64 C++ tools, Windows SDK and NSIS 3.11. Keep the lockfiles. Build dependencies require internet on a fresh machine. Toolchain updates can change binary hashes.

1. In relay run `npm ci` followed by `npm test`. Rebuild after every Worker change. Rust embeds the resulting dist/worker.js.
2. In pc run `cargo test --locked`. In a Windows developer PowerShell with NSIS on PATH, build the installer.

```powershell
$env:RUSTFLAGS = '-C target-feature=+crt-static'
cargo build --locked --release --target x86_64-pc-windows-msvc
if ($LASTEXITCODE) { throw 'Build failed' }
makensis /WX /V2 /DBINARY=target/x86_64-pc-windows-msvc/release/tether.exe setup.nsi
```

3. On Linux, from the repository root, restore executable bits if needed. Run the Android and integration tests with TCP port 8787 free.

```bash
chmod +x android/gradlew integration.sh scripts/*.sh
(cd android && ./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest assembleRelease)
./integration.sh
```

Robolectric writes synthetic views under android/app/build/review. The R8 artifact is android/app/build/outputs/apk/release/app-release-unsigned.apk. On a fresh disposable emulator set ANDROID_SERIAL and run `mkdir screens && scripts/test-device.sh screens`, then `scripts/measure-android.sh android/app/build/outputs/apk/release/app-release-unsigned.apk`. These scripts change emulator settings and replace the test installation. The Windows installer lifecycle fixture runs only on a clean hosted Windows runner. [Test boundaries](Tests.md)

## Release discipline

Review a fixed revision and all build inputs. Confirm the wrapper JAR and pinned distribution checksums against Gradle. Regenerate artwork with `python3 scripts/brand.py` then `python3 scripts/console.py` using Inkscape and ImageMagick if changed. Inspect both themes, monochrome masks and small icons. Run the credential-free checks and manual acceptance. Keep any live provisioning test on a trusted host with a fresh account-scoped token, unique collision-checked Worker and confirmed removal.

In an isolated environment sign only the reviewed optimized APK using Android build tools apksigner and a protected PKCS12 store. Supply passwords by secure prompt. Keep keys, passwords and backups outside the checkout and build artifacts. Run `apksigner verify --verbose --print-certs Tether.apk` and compare the signer SHA-256 with the certificate exported independently from the approved alias. Preserve application ID, signing key and increment version code for updates. Test upgrading before distribution. Verify the Windows installer and disclose its signing status. Generate SHA256SUMS after signing, check extracted archives and verify fresh downloads. Keep the complete bundle hash separate. Use a candidate label until physical acceptance.

## Windows camera lifecycle

The helper creates MediaCapture on its main single-threaded apartment and pumps Windows messages while waiting for WinRT. See [Microsoft's initialization guidance](https://learn.microsoft.com/en-us/uwp/api/windows.media.capture.mediacapture.initializeasync?view=winrt-26100). The Windows camera permission prompt belongs to the local user. Never automate its approval.

Selection uses device enumeration and an authenticated acknowledgement. Only Capture opens the device. The service checks current authorization while waiting. The helper monitors the active console, unlocked desktop, local indicator and service pipe. A blocked call has a bounded lifetime. If necessary the watchdog starts a replacement listener under the same user and exits the stuck process. The new listener takes no camera arguments and still requires a fresh authenticated service request.
