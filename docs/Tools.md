# Choose what your phone can do

Start with [setup](Start.md). Open Tether on Windows and choose **Settings**. Optional pages appear on the phone after you enable them on the paired PC. Tap a page name or swipe. Disable a feature in the same menu to withdraw access. A brief reconnect after a permission change is expected.

## Home

**Never sleep** requests continuous system availability. Tap again to turn it off or use Windows Settings in Tether. It persists through a phone disconnect or a restart. Windows still controls manual sleep, closing the lid and critical battery behavior. The display and screensaver can run normally.

**Display off** requests power saving on the unlocked PC. Some monitors ignore the request. Local input can wake a display. Use **Lock PC** for security.

## Files

1. Choose **Tether Drop** and select a local folder on an NTFS fixed drive. This is the destination for every upload. Choose a dedicated folder outside system, application, startup and cloud-sync locations.
2. The second prompt offers read access to fixed drives present at setup. Choose **No** to share just the folder. **Yes** exposes readable data across the listed drives, including personal documents, even while the owner session is locked. Do not enable this on shared PCs or drives containing secrets.
3. Tap **Browse PC** and authenticate on the phone. If drive access is on, choose **Inbox** or a drive. Open a folder or tap a file to download to **Downloads/Tether**. Tap **Up** for its parent. Listings are paged and can change if the directory changes.
4. **Send file** opens the Android system picker. Pick one file and authenticate. Uploads use the original filename and fail on collision. Rename the source if necessary. Completed uploads carry Internet zone metadata. Never open an untrusted file.
5. Progress, speed and cancellation live on Android. Leave the app open. Temporary connection loss can resume during the same transfer. Closing the app, changing users, long interruptions and restarts can require a fresh transfer. If the final reply is lost, check the destination before retrying. Interrupted uploads can leave a hidden .tether-part file if Windows exits abruptly.

The console helper runs with the owner's standard permissions. System, hidden, reparse, offline and certain sensitive paths are excluded. These filters cannot identify every confidential file. There is no remote command to delete, move, rename or overwrite an existing file. Network drives are unsupported.

## Pulse

CPU and network rates need two samples. Charts retain up to 24 samples while the page is active. GPU reports the busiest available process-engine counter, which can differ from Task Manager's aggregate GPU percentage. Network rates combine active Ethernet, Wi-Fi and mobile broadband interfaces. A working set measures resident pages, including shared memory. Temperature and battery wear are omitted when reliable readings are unavailable.

[Physical checklist](Acceptance.md) · [Security boundaries](Security.md)
