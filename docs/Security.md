# Trust and recovery

The PC listens only through an outbound WebSocket. A dedicated Worker checks separate random role credentials. It can observe timing, message sizes, endpoints and availability and can interrupt service. It cannot establish phone control using those credentials alone.

The QR is a temporary secret. Keep it off screen shares. Noise NK (25519, ChaChaPoly, SHA256) pins the PC public key from the QR. The phone proves a separate invitation secret inside the encrypted channel after the handshake. Windows displays the first eight hex characters of the Noise transcript hash. Approval replaces the invitation secret with a new random phone credential delivered over that session. Android encrypts the local record with an authentication-bound Keystore key. Noise transport counters enforce order and reject replay within a session. Fresh handshakes change transport keys. Requests carry a 15-second clock check. A compromised or unlocked endpoint remains a risk.

The PC stores its keys in an Administrators and SYSTEM protected installation subdirectory. The automatic service uses LocalSystem with restricted privileges. A session helper checks the service process ID and requires the active unlocked desktop. The service checks the session, account SID and executable path. Never grant another person administrator access to a paired PC.

## Actions and permissions

Force is the primary choice in the power dialog. The stock phone app requests fresh Keystore authentication. The PC requires a single-use ticket tied to the paired credential and requested action, presented over a different authenticated session within 60 seconds. The PC cannot independently attest the biometric prompt on a compromised phone. After Windows accepts a power request the running service blocks duplicate requests for 15 seconds. An interrupted connection can leave the outcome unknown.

After authentication, the PC includes its Windows computer name in encrypted status messages. Android shares a filtered model name once per compatible session. Neither label grants access. The service keeps the model in the protected phone connection marker, removed on disconnect and at service startup. Older peers use generic labels. No phone serial number is requested.

Pairing offers a separate, local choice for photos. Declining leaves camera access off. The PC owner can withdraw consent at any time and replacing a phone clears it. The phone cannot enable this permission.

Pause locally to disconnect. Unpair after losing the phone even if it was locked. A compromised Windows administrator account or Cloudflare account warrants revoking credentials, removing the relay and reinstalling on a trusted system. If automatic deletion cannot verify the unique binding, inspect the exact relay name on your own dashboard. Never delete other Workers.

There has been no independent security audit. Complete physical tests before relying on remote access.
