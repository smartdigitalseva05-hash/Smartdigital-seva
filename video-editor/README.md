# Smart Video Editor Pro

An isolated Android-native video editing project. It does not modify the Smart Digital Seva website or its main branch.

## Current implemented scope
- Import multiple video clips from Android's document picker.
- Display an ordered clip timeline list.
- Select, reorder and remove individual timeline clips.
- Undo and redo recent timeline clip changes.
- Capture trim-edit history when the start/end fields are focused, allowing Undo to restore previous trim values.
- Trim each clip independently with its own start/end values; split a selected clip at the preview playhead.
- Automatically save and restore the current draft, selected clip and trim settings.
- Save multiple named project snapshots, reopen them, or delete old snapshots from the in-app project manager.
- Preview the selected clip.
- Add a text watermark and one image/sticker overlay across exported clips (image/sticker positionable in any corner with three size presets; position text in any corner, choose white/yellow/red/cyan text, choose small/medium/large text size and adjust shared overlay opacity.
- Apply adjustable brightness, contrast (-1.0 to 1.0), saturation/lightness (-100 to 100) and hue rotation (-180° to 180°), grayscale, inverted color and optional Gaussian blur filters during export.
- Add a background audio file and loop it to the project duration.
- Set original clip audio and background music volume independently (0–100%).
- Fade background music in at the beginning of the composition.
- Choose Original, 480p, 720p or 1080p output height.
- Choose Original, 16:9 landscape, 9:16 portrait or 1:1 square framing (fit mode).
- Rotate the exported video in 90° steps (0°, 90°, 180°, 270°).
- Apply center crop/zoom presets: full frame, 10% crop or 25% crop.
- Export the composed project as MP4 with progress reporting.
- Save completed exports to Movies/SmartVideoEditor on Android 10+.
- Uses the system document picker; no broad storage permission is requested.

## Remaining advanced modules (not yet implemented)
- Professional multi-track timeline with drag-and-drop clip positioning and waveform tracks.
- Multiple independently timed text/image/sticker layers, editable captions and animated titles.
- Chroma key, speed ramps, advanced color grading/LUTs and more filter controls.
- Voice-over recording, multiple independent audio tracks, audio fade-out and ducking.
- Transitions, keyframes, picture-in-picture and split-screen composition.
- Multiple named projects, proxy media and advanced export controls (bitrate, frame rate and codec).
- AI-assisted captions, background removal and smart reframing (device/cloud capability dependent).

## Build
Run `gradle assembleDebug` from this directory. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Compatibility and limitations
Minimum Android 6.0 (API 23). Codec support, performance, export resolution, HDR and practical project size depend on the phone. This is an evolving multi-clip editor, not yet feature-equivalent to KineMaster. Trim and split positions are stored at millisecond precision. The latest source changes still require a successful Android CI build and device-level playback/export testing before production release.


### Implementation notes
- Tap any timeline row to select and preview that clip; the selected row is highlighted.
- Remove the selected clip's background music with the dedicated Remove music control.
- These changes are source updates; the latest Android build must pass before distributing an APK.

- Duplicate the selected timeline clip with an independent trim identity; each copy can now have its own trim range.
- Clear the timeline with an undoable clip-list operation.

- Set clip speed from 0.25x to 4x for export and selected-clip preview.
- Toggle original clip audio off while retaining the separate background music track.
- Remove incomplete pending MediaStore entries if publishing an export fails.

- Reset the selected clip's trim to its full original duration.
- Choose a custom MP4 export filename; unsafe filename characters are removed.
- Preserve a removed clip's trim metadata so undo can restore the previous clip edit.

### Export workflow improvements
- Cancel an active MP4 export from the editor; cancellation is handled separately from export failures.
- Share the latest completed export from the Android share sheet after it has been published to Movies/SmartVideoEditor (Android 10+).
- The share action remains disabled until a completed export is available in the public Movies collection.

- Autosave trim values, watermark text, contrast, speed and output filename as the editor fields change; watermark and contrast are restored with the draft.
- Cancelled or failed renders now attempt to delete the incomplete temporary MP4 so abandoned exports do not accumulate in app storage.

- Corrected autosave watcher placement and prevented field watchers from overwriting saved trim metadata while a draft is being restored.
- Remove the app-private duplicate export after a successful copy to the public Movies collection, reducing storage use.
- Added independent original-audio/music gain controls and a background music fade-in using Media3 audio processing.

- Added selectable 480p/720p/1080p output height and original/landscape/portrait/square aspect-ratio presets using Media3 Presentation effects.

- Added a saved 90-degree rotation preset control using Media3 ScaleAndRotateTransformation.

- Added persistent center crop/zoom presets using Media3 Crop effects.

- Added an Android image picker for a single persistent image/sticker overlay, combined with text overlays in the Media3 overlay composition.

- Timeline clips now use stable unique identities for trim metadata; duplicate copies retain independent trim ranges through reorder, undo, redo and draft restore. Existing drafts are migrated from URI-keyed trim metadata.

- Added four-corner watermark positioning with persisted project settings.

- Added saved grayscale and inverted color filter presets using Media3 RgbFilter.

- Added an independently adjustable brightness effect with autosaved settings.

- Added optional light and strong Gaussian blur presets; these are export-time effects and may increase render time on lower-end phones.

- Added split-at-playhead: the selected clip is divided into two timeline segments with independent trim keys; undo/redo snapshots now include trim metadata so split can be reversed safely.

- Added adjustable saturation using Media3 HSL effects, with project autosave and restore.

- Upgraded trim fields and split-at-playhead to millisecond precision; existing saved drafts are migrated from second-based trim values automatically.

- Added persisted image/sticker corner placement and small/medium/large sizing controls.

- Added a persisted 0–100% opacity control for text and image overlays.

- Extended HSL controls with independently adjustable hue rotation and lightness, saved in the project draft.

- Added persisted white/yellow/red/cyan text watermark color presets.

- Added small/medium/large text watermark size presets.

- Added trim-field focus snapshots so start/end adjustments can be reverted through the timeline Undo history.

- Added a local named-project manager. Project snapshots are stored in app-private preferences and can be reopened or deleted without cloud upload.

- Export now checks that each imported video, background-audio file, and sticker image can still be opened before starting a render, and identifies the missing media category when access has expired.

- Added independent per-clip original-audio level control (0–100%), persisted per clip and combined with the project-wide original-audio volume during export.

- Named-project saves now ask before replacing an existing project with the same name; deleting a saved project also requires a confirmation step to prevent accidental loss.

- Image/sticker picker supports selecting multiple images in one action. Selected image layers are saved/restored with the project, exported together, and can be cleared as a group. Each sticker now has independent position (four corners), size (small/medium/large) and opacity (0–100%) settings, persisted by image URI; legacy projects migrate using the previous shared defaults.
