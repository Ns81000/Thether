<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="brand/wordmark-dark.png">
    <img src="brand/wordmark-light.png" width="270" alt="Tether">
  </picture>
</p>

<p align="center"><strong>One phone. One Windows PC. Your own relay.</strong></p>

Check a Windows PC from Android, lock it remotely and transfer a file you left at home. Tether uses your own Cloudflare relay over the internet. There is no LAN discovery. Optional tools stay out of the way until you enable them on Windows.

[Setup guide](docs/Start.md) · [Using V4](docs/Tools.md) · [All versions](https://github.com/Ns81000/Thether/releases) · [Project website](https://ns81000.github.io/Thether/)

<p align="center">
  <img src="docs/screens/light.png" width="32%" alt="Light dashboard showing uptime, charging, Lock PC, camera and power controls">
  <img src="docs/screens/dark.png" width="32%" alt="The same dashboard in the system dark theme">
  <img src="docs/screens/lock.png" width="32%" alt="Locked remote requiring device authentication">
</p>

*Simulated screens rendered by the Android app with synthetic data. Screen protection stays enabled on your phone.*

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/connected-dark.png">
    <img src="docs/screens/connected.png" width="640" alt="Windows showing a connected phone, Pause connection and Camera access">
  </picture>
</p>

*Windows management view rendered in Wine with a simulated phone. The PC name and phone model travel over the encrypted connection.*

## What you can do

| Page | Use it for |
| --- | --- |
| Home | Check uptime and battery, lock the PC, turn displays off, prevent automatic sleep and control power. |
| Files | Browse approved locations, download files and send files to a designated folder. |
| Pulse | View live CPU, memory, drive, network and supported GPU measurements. |

<p align="center">
  <img src="docs/screens/drop.png" width="36%" alt="Files page with authenticated browsing and upload">
  <img src="docs/screens/pulse.png" width="36%" alt="Pulse showing simulated PC resource use">
</p>

These app screens use sample files and readings. Camera access remains a separate opt-in for a single photo on the unlocked PC.

## Get started

**4.0.1 · stable.** Review the [release notes](RELEASE-NOTES.md) and [physical checks](docs/Acceptance.md) before relying on it. Windows setup is unsigned.

[Windows installer](https://github.com/Ns81000/Thether/releases/download/v4.0.1/Tether-Setup.exe) · [Android APK](https://github.com/Ns81000/Thether/releases/download/v4.0.1/Tether.apk) · [SHA-256](https://github.com/Ns81000/Thether/releases/download/v4.0.1/SHA256SUMS) · [Android signer](https://github.com/Ns81000/Thether/releases/download/v4.0.1/SIGNER.txt) · [Installers and guide](https://github.com/Ns81000/Thether/releases/download/v4.0.1/Tether-4.0.1-Installers.zip)

You need a Windows 11 x64 PC you administer, an Android 11 or later phone with a camera and secure screen lock, internet on both devices, and your own Cloudflare Free account with workers.dev enabled. No router changes or developer tools are required to install.

1. [Prepare your relay and verify both downloads](docs/Start.md). Windows binaries are unsigned. Keep Windows protections enabled.
2. Run **Tether-Setup.exe** as the signed-in owner. Supply a short-lived Cloudflare token locally. Revoke it after setup. Save your work and restart Windows when prompted.
3. Install **Tether.apk** on the phone. Open **Tether → Pair phone** on Windows. Scan in Tether, check all eight characters and confirm on the PC. Authenticate on the phone.
4. Choose whether to allow photos on the PC. Try mobile data. Tap the uptime display to refresh. [See setup screens, recovery and removal](docs/Start.md).

**Upgrading from 4.0.0?** Install the new Windows build, restart and update Android in place. Your existing V4 relay is ready to use. The installer clears the old local sign-in history.

**Upgrading from V1–V3?** Install Windows first, restart, then update Android with the same signer. Pairing is preserved. For Drop choose **Settings → Upgrade relay** on the PC. This one-time change requires a temporary token for your original account. Revoke it afterward.

**Power actions can discard unsaved work.** Hold Restart or Shut Down for two seconds. The dialog offers immediate force with fresh authentication, a normal Windows request, or Cancel. A disconnected PC may still be running.

### Optional PowerShell download for Windows 11

Copy the entire block into Windows PowerShell. It checks the download and prints the file path. Verify the publisher and a separately trusted checksum before opening the installer.

```powershell
& {
  $ErrorActionPreference = 'Stop'
  $base = 'https://github.com/Ns81000/Thether/releases/download/v4.0.1'
  $dir = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString())
  New-Item -ItemType Directory -Path $dir | Out-Null
  $file = Join-Path $dir 'Tether-Setup.exe'
  try {
    Invoke-WebRequest -UseBasicParsing "$base/SHA256SUMS" -OutFile "$dir/hashes.txt"
    $lines = @(Get-Content "$dir/hashes.txt" | Where-Object { $_ -match 'Tether-Setup\.exe' })
    if ($lines.Count -ne 1 -or $lines[0] -cnotmatch '^([0-9a-fA-F]{64})  Tether-Setup\.exe$') { throw 'Invalid checksum list' }
    $expected = $Matches[1]
    Invoke-WebRequest -UseBasicParsing "$base/Tether-Setup.exe" -OutFile $file
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash -ne $expected) { throw 'Checksum mismatch' }
    Write-Output $file
  } catch {
    Remove-Item -LiteralPath $dir -Recurse -Force
    throw
  }
}
```

## What stays private

The service connects outbound. A Worker in your account routes encrypted messages. It can observe timing, sizes, IP addresses and connection state. Your PC and phone authenticate the channel and encrypt commands, file contents, status and images end to end. There is no application message queue, photo history or telemetry. Saving to the gallery can enable your own cloud backup. [Trust boundaries and recovery](docs/Security.md)

The PC must be awake and online. Status and power can work before sign-in. Lock and photos need your unlocked owner session. Windows can refuse requests. Losing contact never confirms a shutdown. For **PC unavailable**, check Windows Services, Pause, internet and Cloudflare limits. For camera problems, check consent, desktop privacy settings and the [troubleshooting guide](docs/Start.md).

## Build and contribute

[Architecture and build](docs/Build.md) · [Test boundaries](docs/Tests.md) · [Changelog](CHANGELOG.md) · [MIT License](LICENSE) · [Dependencies and rights](THIRD_PARTY.md) · [Source archive](https://github.com/Ns81000/Thether/releases/download/v4.0.1/Tether-4.0.1-Source.zip)

For a bug, include versions, expected and observed behavior, and the shortest safe reproduction. Remove device details and account data. Follow [security reporting guidance](SECURITY.md) for sensitive issues.
