# Tether 4.0.1 · stable

Tether connects one Android phone to its owner's Windows 11 PC over an encrypted channel through a user-owned Cloudflare relay. This release keeps the existing pairing and adds optional pages. The Android app requires Android 11 or newer.

## What changed since the preview

4.0.1 replaces the 4.0.0 preview. Touch, keyboard input, Peek and Guardian have been removed from both apps. Windows no longer subscribes to sign-in events. Upgrading removes the old local history. The separately authorized, single-photo camera feature is unchanged.

## Upgrade

1. Compare the downloads with SHA256SUMS and check the Android certificate against your existing copy. Windows installers are unsigned. Keep Windows protections enabled.
2. Install Windows first and restart. Update Android in place. Basic controls continue to work through an existing relay.
3. If you already upgraded the V4 relay, skip this step. For Drop on a V1–V3 relay, open Windows **Settings → Upgrade relay**. Use the same Cloudflare account and a fresh, temporary Workers Scripts Edit token scoped to that account. Revoke the token immediately afterward. This step updates the matching Tether Worker and preserves its binding and pairing. New installations already include this relay.
4. Enable each optional feature locally. Replacing a phone resets all grants. There is no local network discovery.

## Highlights

- **Drop** supports authenticated browsing, downloads to Downloads/Tether and uploads to one Windows folder. Fixed-drive read access needs separate local consent. Uploads cannot overwrite existing files. Keep both apps connected and the phone foregrounded. Brief interruptions can resume in the same active session.
- **Pulse** takes on-demand snapshots of CPU, memory, optional GPU engine utilization, storage, network rates and large working sets. Missing values display as unavailable.
- **Never sleep** persists across restarts until disabled or the pairing is revoked. **Display off** requests monitor power saving. User activity may wake displays immediately.

## Before relying on the release

Test file recovery, power behavior, graphics drivers, Windows session changes and authentication on real devices. Simulated and hosted checks cannot establish physical reliability. A paired phone with drive access can read sensitive personal files even while Windows is locked. Prefer a dedicated transfer folder. Cloudflare Free quotas and network conditions limit throughput.
