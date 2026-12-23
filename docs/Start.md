# Connect your phone to your PC

Allow time to set up Cloudflare and restart Windows. Use only your own devices. Save work, keep both clocks automatic and stay near the PC during pairing.

## 1. Verify the files

Use the publisher's versioned release. With the offline bundle, extract it first. Open SHA256SUMS in a text editor. Open PowerShell in the directory with the installers and run `Get-FileHash .\Tether-Setup.exe, .\Tether.apk -Algorithm SHA256`. Compare every character of each hash. Check the archive itself against its separate digest before extraction. Stop on any mismatch. Keep SIGNER.txt separately for upgrades.

Windows binaries are unsigned. SmartScreen or UAC may show an unknown publisher. A checksum alone cannot authenticate a publisher. Leave antivirus and operating system policies in place. Stop if the origin is uncertain or your device blocks installation.

## 2. Create a temporary token

1. In the [Cloudflare dashboard](https://dash.cloudflare.com/) select your **Free** account. Open **Workers & Pages**, enable your workers.dev subdomain and copy the 32-character **Account ID** from the account overview. No custom domain or paid subscription is required. Stop at a payment prompt.
2. Under **My Profile → API Tokens → Create Token → Custom token**, grant **Account → Workers Scripts → Edit** for that single account. Set a short expiry and create the token. This permission can change other scripts in the account. Do not use a global key, grant zone access or share the token.
3. Enter it only in Tether's local Windows setup window. Never send it to the app publisher. The token stays in process memory during provisioning. Routine remote use requires no management token.

## 3. Install on Windows

Sign in to the Windows 11 x64 desktop as the intended administrator. Open **Tether-Setup.exe** and use that same account at UAC. Enter the ID and token and choose **Deploy relay**. Setup creates a randomly named Worker with a SQLite-backed Durable Object on the Free plan and checks readiness. Wait for setup to finish. **Revoke the token** in Cloudflare even if setup fails. Clear clipboard history if used. Save your work. Choose **Restart now** and click **Finish**, or choose **I will restart later** and restart manually. Sign in again before testing Lock or Camera.

<img src="screens/setup.png" width="510" alt="Local setup dialog with empty Account ID and token fields">

Open **Tether** from Start. The automatic **Tether PC Remote** service handles status and power. The session helper starts at sign-in for Lock and optional photos. There is no tray icon. Record the exact Worker name shown under the **Settings** gear privately for recovery.

<img src="screens/manage.png" width="510" alt="Windows management before pairing, with photos disabled">

*Both Windows dialogs are simulations rendered from the Windows binary under Wine. Windows 11 appearance may vary.*

## 4. Install on Android

On an Android 11+ phone with a secure PIN, password or pattern, open the APK download from the same release or transfer the verified file by USB. In Files, tap **Tether.apk**. If permitted, allow installs from this source temporarily under **Settings → Apps → Special app access → Install unknown apps**. Install, then turn that permission off. Keep Play Protect enabled. Distribution is by signed APK outside Google Play. Work profiles, manufacturer policy and Android developer verification rules in your region can restrict installation. Stop if blocked. See [Android developer verification](https://developer.android.com/developer-verification).

## 5. Pair and check access

<img src="screens/pair.png" width="205" alt="Simulated Android first launch with Scan QR code">

1. On Windows choose **Pair phone**. If you already paired a device, **Replace phone** revokes it and resets photo permission after you confirm. Keep the two-minute QR private.
2. On the phone choose **Scan QR code** and allow camera access for scanning. Keep Tether open. Check the same eight characters on both devices before clicking **Codes match** on Windows. Choose **Reject** on mismatch. Authenticate on Android to save. Windows will ask once whether to allow individual photos. Declining keeps the rest of Tether available. After an interruption or failed save, unpair locally and start over.
3. Turn off phone Wi-Fi and check **Online**, uptime and available battery status on mobile data. On Windows try **Pause connection**, check that controls become unavailable, then **Resume connection**. Tether locks on cold launch, device lock and after 30 seconds away. Android uses strong biometrics or your device credential.
4. Tap **Lock PC** once. **PC locked** means Windows reported a locked session. **Lock request accepted** means Windows accepted the request and the lock state is still unknown. The foreground dashboard refreshes about every four seconds. Tap the uptime display or connection status to refresh sooner.
5. Hold **Restart** or **Shut Down** for two seconds. Release early or drag outside to cancel. TalkBack activation opens the same dialog. **Force can discard unsaved work for every signed-in user.** To proceed immediately, choose the force button and authenticate again. Choose the normal option to let Windows check for blocking apps, or **Cancel**. Acceptance does not prove completion. If the connection drops, check the PC before trying again. Commands are never replayed automatically.

### Reading the controls

The green **Phone connected** light on Windows means the service has an authenticated session with a phone. Amber **Relay online · Phone away** means the service can reach the relay and has no current phone session. Leaving Android closes its session. The switch between the two devices pauses or resumes access. The current action is written under the switch.

<img src="screens/connected.png" width="510" alt="Simulated connected phone with photos enabled on Windows">

On Android, a light travels along the cord when you request a refresh or use a control. Read the status text for the actual result. The camera dial shows the selected name. Holding a power dial advances its marker. Reaching the end opens the confirmation dialog. Nothing is sent on release alone.

## 6. Optional photos

With everyone present informed, accept the pairing prompt on Windows or turn on **Photos** later and confirm. In **Windows Settings → Privacy & security → Camera**, allow camera access and desktop apps if appropriate. Keep the owner desktop unlocked. Open the picker to refresh devices. Match the name and short identifier. Capture uses a local banner and Windows camera controls. Stop if the expected local indication is missing. Choosing a camera saves its device identifier on the PC immediately after validation. No photo is needed. The first successful capture also saves the default if you have never selected a device. Choose another explicitly if missing. Retake, Close or leaving the app discards the in-memory photo. Only **Save to gallery** writes a copy. Switch **Photos** off on Windows to revoke access at any time.

## Troubleshooting and recovery

- **PC unavailable or reconnecting** — Check power, internet, Windows Services, Pause and the workers.dev subdomain. Sleep suspends access. Wait for networking after wake. For quota errors check Workers usage and wait for the free allowance to reset. If provisioning was interrupted, check your dashboard for the newly created Worker before retrying. Preserve unrelated Workers.
- **Lock or camera unavailable** — Check that the original Windows owner is signed in and the local desktop is unlocked. Close other camera apps, verify privacy settings and reopen the picker. If a capture is interrupted, unlock the PC and wait for status to refresh. The helper cancels the operation or restarts if blocked. Choose Capture again only when ready. If controls stay unavailable, sign out and back in.
- **Lost or replaced phone** — Unpair immediately on Windows, even while offline. The **… → Forget PC** command on Android removes only the local pairing. Pair afresh after changing the device lock if keys become unavailable.
- **Update** — Verify both hashes, release compatibility and the saved Android signer. Install Windows first, restart and then update Android in place. No new relay is required. Update both devices to use the new force confirmation. Check Windows Installed Apps and Android App info for 2.1.0, then test the existing pairing. A differently signed test APK requires uninstall and fresh pairing. Stop on unexpected signer changes. Back up work before upgrading. If installation fails, check the service and prior version before retrying. Do not overwrite configuration manually.
- **Remove** — Choose **Settings → Delete relay** before uninstall with a new temporary token for the same account. Verify the exact Worker disappeared, then revoke the token. Uninstall from **Settings → Uninstall Tether** or Windows Installed Apps and sign out or reboot. Local uninstall alone leaves the relay. If already uninstalled, remove only a deployment you can identify independently in your own dashboard. Remove Tether on Android. Explicitly saved gallery photos remain.

Read [trust and recovery](Security.md) and complete the [physical checklist](Acceptance.md).
