# Smart Video Editor Pro

An isolated Android-native video editing project. It does not modify the Smart Digital Seva website or its main branch.

## Current implemented scope
- Import multiple video clips from Android's document picker.
- Display an ordered clip timeline list.
- Move the first clip up/down and remove the last clip.
- Preview the first clip.
- Trim the first clip by start/end seconds.
- Add a background audio file and loop it to the project duration.
- Export the composed project as MP4 with progress reporting.
- Save completed exports to Movies/SmartVideoEditor on Android 10+.
- Uses the system document picker; no broad storage permission is requested.

## Planned advanced modules (not yet implemented)
- Per-clip trim handles and multi-track timeline editing.
- Text, titles, captions, stickers, image overlays and watermark layers.
- Filters, color grading, blur, chroma key and speed ramps.
- Voice-over recording, audio volume controls, fade in/out and audio ducking.
- Transitions, keyframes, picture-in-picture and split-screen.
- Project save/restore, undo/redo, proxy media and export presets.
- AI-assisted captions, background removal and smart reframing (device/cloud capability dependent).

## Build
Run `gradle assembleDebug` from this directory. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Compatibility and limitations
Minimum Android 6.0 (API 23). Codec support, performance, export resolution, HDR and practical project size depend on the phone. This is an evolving multi-clip editor, not yet feature-equivalent to KineMaster. Device-level playback and export testing is required before production release.
