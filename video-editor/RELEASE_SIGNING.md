# Smart Video Editor Pro — signed APK updates

The in-app updater downloads only a newer release APK, checks its SHA-256 digest against the release manifest, checks the package/version, and then opens Android's installer. Android's install confirmation and the per-app “Install unknown apps” permission remain mandatory.

## One-time GitHub signing setup

Create a permanent Android release keystore on a trusted computer. Keep a private backup; never commit the keystore to this repository.

```bash
keytool -genkeypair -v -keystore smart-video-editor-release.jks -alias smartvideoeditor -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 smart-video-editor-release.jks
```

On macOS, use `base64 -i smart-video-editor-release.jks | tr -d '\n'` for the second command.

In GitHub repository **Settings → Secrets and variables → Actions**, add these repository secrets:

- `ANDROID_KEYSTORE_BASE64` — the complete base64 output from the keystore file
- `ANDROID_KEYSTORE_PASSWORD` — keystore password
- `ANDROID_KEY_ALIAS` — `smartvideoeditor` (or the alias you created)
- `ANDROID_KEY_PASSWORD` — key password

Then open **Actions → Smart Video Editor Signed Release → Run workflow**. A successful run publishes the signed APK and `update.json` as assets of a GitHub Release. The app checks that release manifest automatically at startup.

## Important first-install migration

Earlier CI debug APKs were signed with temporary runner-generated debug keys. Android will reject an update signed with the new permanent release key. Before moving to the first signed release, export/backup any projects from the currently installed app, uninstall that old debug-signed app, and install the first signed release APK once. This one-time signature migration may remove app-local data if it is not backed up. After that, future releases signed with the same keystore can update the installed app while retaining its app data.

Do not lose the keystore or its passwords: Android requires the same signing identity for every future in-place update. If the key is lost, users must uninstall and reinstall again.


The normal Android CI workflow also compiles the updater on every editor-source change; signed publishing is a separate manual workflow so signing secrets are never needed for ordinary debug builds.
