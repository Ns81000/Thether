# Tether 4.0.0 · validation candidate

Tether connects one Android phone to its owner's Windows 11 PC over an encrypted channel through a user-owned Cloudflare relay. This release keeps the existing pairing and adds optional pages. The Android app requires Android 11 or newer.

## Upgrade

1. Compare the downloads with SHA256SUMS and check the Android certificate against your existing copy. Windows installers are unsigned. Keep Windows protections enabled.
2. Install Windows first and restart. Update Android in place. Basic controls continue to work through an existing relay.
3. For Drop or Touch on an older relay, open Windows **Settings → Upgrade relay**. Use the same Cloudflare account and a fresh, temporary Workers Scripts Edit token scoped to that account. Revoke the token immediately afterward. This step updates the matching Tether Worker and preserves its binding and pairing. New installations already include this relay.
4. Enable each optional feature locally. Replacing a phone resets all grants. There is no local network discovery.

## Highlights

- **Drop** supports authenticated browsing, downloads to Downloads/Tether and uploads to one Windows folder. Fixed-drive read access needs separate local consent. Uploads cannot overwrite existing files. Keep both apps connected and the phone foregrounded. Brief interruptions can resume in the same active session.
- **Pulse** takes on-demand snapshots of CPU, memory, optional GPU engine utilization, storage, network rates and large working sets. Missing values display as unavailable.
- **Touch** offers mouse gestures, text entry and a hold-to-view cursor crop after local Windows approval. The PC shows an indicator. Escape, locking and loss of the session stop control.
- **Guardian** shows up to eight recent local failed sign-in or unlock events when Windows logs them. Encrypted timestamps are available when the app reconnects. No lock-screen photography, passwords or background push.
- **Never sleep** persists across restarts until disabled or the pairing is revoked. **Display off** requests monitor power saving. User activity may wake displays immediately.

## Before relying on the release

Test file recovery, power behavior, auditing, graphics drivers, control latency, Windows session changes and authentication on real devices. Simulated and hosted checks cannot establish physical reliability. Windows Hello and PIN failures do not always emit supported audit events. A paired phone with drive access can read sensitive personal files even while Windows is locked. Prefer a dedicated transfer folder. Cloudflare Free quotas and network conditions limit throughput.
