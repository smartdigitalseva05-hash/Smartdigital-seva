# Smart Video Editor Pro — permanent signed APK updates

The app checks the latest public GitHub Release manifest, downloads only a higher-version APK, verifies its SHA-256 digest, confirms the Android package and version, then opens Android's installer. Android's install confirmation and the per-app “Install unknown apps” permission remain mandatory.

## One-time permanent signing setup

Create the release keystore on a trusted computer. Keep at least two secure offline backups. Never commit the keystore or passwords to GitHub source code.

```bash
keytool -genkeypair -v -keystore smart-video-editor-release.jks -alias smartvideoeditor -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 smart-video-editor-release.jks
```

On macOS, use `base64 -i smart-video-editor-release.jks | tr -d '\n'` for the second command.

In GitHub repository **Settings → Secrets and variables → Actions**, add these four repository secrets:

- `ANDROID_KEYSTORE_BASE64` — complete base64 output
- `ANDROID_KEYSTORE_PASSWORD` — keystore password
- `ANDROID_KEY_ALIAS` — `smartvideoeditor` (or your chosen alias)
- `ANDROID_KEY_PASSWORD` — key password

Do not send these secrets in chat or put them in source files.

## Automatic future updates

After the four secrets exist, every push to `video-editor-prototype` that changes files under `video-editor/` automatically:
1. Runs the unit tests and builds a release APK
2. Verifies the APK's signing and calculates its SHA-256
3. Assigns a higher Android version code and a unique release version
4. Publishes `Smart-Video-Editor-Pro.apk` and `update.json` to GitHub Releases

The app checks the latest release manifest on startup. Users choose Update, and Android asks them to confirm installation. A manual run is also available under **Actions → Smart Video Editor Signed Release → Run workflow**.

## One-time migration from earlier debug APK

The earlier CI debug APKs used temporary debug signing keys. Android cannot update those in place with the new permanent release key. Back up/export projects first, uninstall the old debug APK, then install the first permanent signed release once. App-local data may be lost if it is not backed up.

After this one-time migration, every future release must use the exact same keystore and passwords. Keep secure backups forever; losing the signing key means users must uninstall and reinstall to move to a new key.

## What still needs owner action

The repository cannot create or recover your private signing key or enter GitHub secrets on your behalf. The automatic pipeline becomes live only after the four secrets above are configured and the first signed release succeeds.
