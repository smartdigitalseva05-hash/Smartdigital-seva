# Jan Sahayak update-signing setup

The Android app now verifies an RSA-3072 / SHA-256 signature over the exact raw `manifest.json` bytes before parsing or installing an update. The matching public key is pinned in `MainActivity.java`.

## One-time owner action

1. Open **Settings → Secrets and variables → Actions** in this GitHub repository.
2. Select **New repository secret**.
3. Set the name to `JAN_SAHAYAK_UPDATE_PRIVATE_KEY`.
4. Paste the complete contents of the separately supplied `jan-sahayak-update-private.pem` file, including the PEM BEGIN/END lines.
5. Save. Never commit the private key to the repository or share it publicly.

The content-release workflow signs `manifest.json` and publishes `manifest.sig`. If the secret is missing, publishing intentionally fails closed; the app rejects unsigned or incorrectly signed updates and continues using its last known-good content.

Keep a secure offline backup of the private key. If it is lost or compromised, rotate the keypair and publish a new APK containing the matching public key.