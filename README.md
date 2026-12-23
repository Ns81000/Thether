<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="brand/wordmark-dark.png">
    <img src="brand/wordmark-light.png" width="270" alt="Tether">
  </picture>
</p>

<p align="center"><strong>One phone. One Windows PC. Your own relay.</strong></p>

Check your PC from mobile data, lock it if you stepped away, or request a restart. Tether shows uptime and available battery information. With your permission on the PC, you can also take a single photo from a camera you choose.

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

## Get started

**[Download Tether 3.0.0](https://github.com/Ns81000/Thether/releases/tag/v3.0.0)** · [Website and screenshot gallery](https://ns81000.github.io/Thether/) · [All versions](https://github.com/Ns81000/Thether/releases)

This is a validation candidate. Check the [release notes](RELEASE-NOTES.md) and [physical checks](docs/Acceptance.md) before relying on Tether.

[Windows installer](https://github.com/Ns81000/Thether/releases/download/v3.0.0/Tether-Setup.exe) · [Android APK](https://github.com/Ns81000/Thether/releases/download/v3.0.0/Tether.apk) · [SHA-256](https://github.com/Ns81000/Thether/releases/download/v3.0.0/SHA256SUMS) · [Android signer](https://github.com/Ns81000/Thether/releases/download/v3.0.0/SIGNER.txt) · [Installers and guide](https://github.com/Ns81000/Thether/releases/download/v3.0.0/Tether-3.0.0-Installers.zip)

You need a Windows 11 x64 PC you administer, an Android 11 or later phone with a camera and secure screen lock, internet on both devices, and your own Cloudflare Free account with workers.dev enabled. No router changes or developer tools are required to install.

1. [Prepare your relay and verify both downloads](docs/Start.md). Windows binaries are unsigned. Keep Windows protections enabled.
2. Run **Tether-Setup.exe** as the signed-in owner. Supply a short-lived Cloudflare token locally. Revoke it after setup. Save your work and restart Windows when prompted.
3. Install **Tether.apk** on the phone. Open **Tether → Pair phone** on Windows. Scan in Tether, check all eight characters and confirm on the PC. Authenticate on the phone.
4. Choose whether to allow photos on the PC. Try mobile data. Tap the uptime display to refresh. [See setup screens, recovery and removal](docs/Start.md).

**Upgrading from 1.x or 2.x?** Run the new Windows installer first, restart, then update Android using the same signer. Keep the existing pairing and relay. No new cloud token is needed for an in-place upgrade.

**Power actions can discard unsaved work.** Hold Restart or Shut Down for two seconds. The dialog offers immediate force with fresh authentication, a normal Windows request, or Cancel. A disconnected PC may still be running.

### Optional PowerShell download for Windows 11

Copy the whole block into Windows PowerShell. It verifies the download and prints the path. You choose when to open the file. A checksum from the same release detects corruption. Check the publisher and compare with a separately trusted digest if available.

```powershell
& {
  $ErrorActionPreference = 'Stop'
  $base = 'https://github.com/Ns81000/Thether/releases/download/v3.0.0'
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

The service connects outbound. A Worker in your account routes encrypted messages. It can observe timing, sizes, IP addresses and connection state. Your PC and phone authenticate the channel and encrypt commands, status and photos end to end. There is no application message queue, photo history or telemetry. Saving to the gallery can enable your own cloud backup. [Trust boundaries and recovery](docs/Security.md)

The PC must be awake and online. Status and power can work before sign-in. Lock and photos need your unlocked owner session. Windows can refuse requests. Losing contact never confirms a shutdown. For **PC unavailable**, check Windows Services, Pause, internet and Cloudflare limits. For camera problems, check consent, desktop privacy settings and the [troubleshooting guide](docs/Start.md).

## Build and contribute

[Architecture and build](docs/Build.md) · [Test boundaries](docs/Tests.md) · [Changelog](CHANGELOG.md) · [MIT License](LICENSE) · [Dependencies and rights](THIRD_PARTY.md) · [Source archive, pending](https://github.com/Ns81000/Thether/releases/download/v3.0.0/Tether-3.0.0-Source.zip)

For a bug, include versions, expected and observed behavior, and the shortest safe reproduction. Remove device details and account data. Follow [security reporting guidance](SECURITY.md) for sensitive issues.
