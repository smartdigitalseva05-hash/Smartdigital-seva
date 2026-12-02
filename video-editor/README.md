# Smart Video Editor

An isolated Android-native video editing prototype. It does not modify the Smart Digital Seva website or its main-branch files.

## Current prototype scope
- Pick a video using Android's document picker (no broad storage permission).
- Preview the selected video.
- Set start/end trim points in seconds.
- Export the trimmed clip as MP4 using AndroidX Media3 Transformer.
- Save the completed MP4 to the device Movies collection.

## Build
Open this folder in Android Studio, or run:
`gradle assembleDebug`

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Compatibility
Requires Android 6.0 (API 23) or later. Encoding speed, supported formats, HDR behavior, and maximum practical resolution depend on the phone's hardware and Android media codecs.

This is an initial functional editor, not yet a KineMaster-equivalent multi-track editor. Device-level testing is required before calling it production-ready.
