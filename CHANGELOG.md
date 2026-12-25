# Changelog

## 4.0.1 · stable

- Kept Home, Drop and Pulse. Removed Touch, keyboard control, Peek and Guardian, including the Windows input and event-monitoring code.
- Preserved existing pairing, relay and active feature settings on upgrade. The Windows installer removes the retired sign-in journal.
- Added tests for obsolete permissions, upgrade cleanup and Android navigation.

## 4.0.0 · withdrawn preview

- Added opt-in Drop, Pulse, Touch with text and Peek, and Guardian failure timestamps.
- Added continuous system availability and a separate display power request.
- Introduced a bounded, higher-throughput relay option with existing-pair migration. Preserved legacy controls and the signing identity check.

## 3.0.0 · candidate

- Simplified both dashboards with a shared T mark, a blue wave that responds to activity, and light and dark themes.
- Added encrypted device labels with generic names for older peers. The phone model is cleared on disconnect.
- Replaced the large control illustrations with scalable line icons, a prominent Lock PC action and hold progress on each power row.

## 2.1.0 · candidate

- Android now shows a tactile remote with a live activity light, physical key feedback, shutter and hold dials.
- Windows distinguishes relay availability from an authenticated phone. A single switch pauses access. Settings groups maintenance actions.
- Added high-DPI support, sharper brand assets and matching installer artwork.

## 2.0.0 · candidate

- New identity and day and night dashboards. Tap the illustrated PC to refresh.
- Windows setup offers a restart. Pairing offers optional photos without a persistent checkbox.
- Independent status updates and camera discovery, confirmed lock state and automatic network recovery.
- Force is offered immediately with a warning and fresh authentication. Normal requests remain available.

## 1.0.0 · candidate

- Initial one-phone remote, foreground Android dashboard and Windows automatic service.
- Owner-operated encrypted relay, two-minute QR pairing and local revocation.
- Confirmed power actions and optional single photos with visible local indication.
- Windows installer, manual upgrades, relay removal and offline setup guide.
- Save camera selections before capture and recover the helper after an interrupted camera request.
- Run camera initialization on the Windows UI thread and stop Android connection timers when inactive.
- Distribute first-party source under MIT.
