# Five-minute check after setup

Use a test PC with saved work. Stop at any unexpected result.

- **0–1 min** Switch the phone to mobile data. Pair, compare codes and confirm. Check uptime and battery. Open recent apps and confirm no sensitive preview. Verify screenshots are blocked.
- **1–2 min** Background for 31 seconds and check reauthentication. Lock the phone and check again. Pause and resume from Windows. Verify stale values disappear and controls disable.
- **2–3 min** Confirm photos are unavailable before consent. Enable locally. Verify camera name, hardware light and local banner on Capture. Test Close, Retake and Save. Check that only the explicit save appears in the gallery.
- **3–4 min** Disconnect the selected camera. Confirm no silent fallback. Check a short power press and dragging away send nothing. With TalkBack check the confirmation and cancel it. Test Lock while physically present and sign back in.
- **4–5 min** Revoke the phone on Windows. Confirm the phone cannot reconnect. Check code expiry separately and repeat pairing. Verify versions and record the Android certificate SHA-256.

Allow additional time for sleep/resume, network changes, reboot before sign-in, refusal, force warning, upgrade and removal. Only test a real power request on a disposable PC with everyone signed out or prepared for interruption.

## Extended checks before relying on the candidate

- Check the setup and management windows at 100%, 125%, 150% and 200% scaling, including moving between monitors. Check the sharpness of the logo, keyboard focus, connected and paused indicators, local Camera access switch and the QR code.
- Switch both systems between light and dark themes. Check that device names update after connecting and the Android lock screen hides the PC name. Try large text, TalkBack and reduced motion. Release each power row early, interrupt it by backgrounding the app and confirm no request is sent. Check that a completed hold opens a dialog. Cancel and confirm the PC stays on.

Record pass, fail or pending with versions and conditions. Keep identifying details private.

- Confirm the installer offers Restart now and Restart later. Verify Later leaves the PC running. After saving work, restart and check the session helper starts.
- Fresh Windows 11 x64 and Android 11 or 13. Verify the same owner at UAC. Reject mismatched codes and let a QR expire. Replace a phone and check that the former phone stays revoked and consent resets.
- Boot without internet. Restore networking before sign-in, check status and confirm that interactive controls stay disabled. Lock, then unlock the desktop. Confirm the phone updates without relaunching it. Tap the uptime display for a manual refresh. Switch Windows users and check the helper remains bound to the original owner. Test a long outage, sleep and wake, a relay interruption and network changes. Confirm no command repeats.
- Try denied permissions, a busy camera, duplicate names, hardware shutter, portrait orientation and a lock during capture. Verify the local banner, OS indicator, cleanup, and helper recovery after timeout without repeating a capture. No unintended saved files.
- Check light and dark, large text, TalkBack and reduced motion. Measure ten idle minutes connected and ten offline separately with scripts/measure-pc.ps1 elevated in the source tree. Record CPU, private working set, network bytes and recovery latency. Check growth over repeated sessions.
- On dedicated hardware only, verify ordinary refusal, immediate force confirmation for both actions with fresh authorization, cancellation and an unknown outcome on disconnect. Check manual upgrade preserves settings. Check failed installation rollback, relay identity before deletion, verified absence, token revocation, uninstallation and removal of startup and service entries.
- With consent enabled, select the second camera and close the app without capturing. Reopen and authenticate. Confirm the exact device is retained. Remove it, return to the picker and verify Capture stays disabled until an explicit choice. With a photo in progress, revoke consent or lock Windows. Confirm the camera closes and no photo arrives. Restore access and test Lock and a new capture without signing out.

## Version 4 physical checks

- Upgrade a dedicated V3 installation in place. Confirm legacy functions, same signer, retained pairing and optional relay upgrade. Verify the intended Worker identity first. Do not test on unrelated deployments.
- Enable Drop with a scratch directory. Check denial outside the grant, duplicate names, path traversal, links, hidden entries, low space, empty files and interrupted transfer. Compare independent SHA-256 digests both ways. Check locked owner, switched user and signed-out behavior. Disable midway and confirm no new access.
- Test Touch approval, refusal, cancellation, Escape, user switch, lock during drag, elevated prompts, multiple displays and rapid network loss. Verify no delayed text replay or stuck button. Inspect the banner and Peek release. Measure input latency over mobile data.
- Compare Pulse with Windows tools. Record CPU, memory, battery and traffic on matched V3 and V4 machines when idle, active and after leaving each page. Verify silent disabled modes.
- Check Never sleep across restarts and phone disconnects, user sleep, battery protections and restoration. Verify display wake with local input.
- With a dedicated test account and failure auditing enabled, compare Guardian events with Event Viewer, including offline delivery, disabling and re-pairing. Avoid triggering account lockout. Confirm no success notifications and no camera operation on a locked desktop.
