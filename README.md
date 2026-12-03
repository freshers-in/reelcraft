# PhotoReel Maker

Native Android app (Kotlin, Jetpack Compose, Material 3, MVVM) that turns photos into an MP4
reel with per-photo timings, automatic numbering, bottom captions, background music and
one-tap sharing to Instagram, YouTube and Facebook. Everything runs on the device; the app
has no INTERNET permission.

## Build setup

| Item | Version |
| --- | --- |
| Android Gradle Plugin | 9.4.0 (built-in Kotlin) |
| Gradle | 9.6.0 (wrapper included) |
| Kotlin / Compose compiler | 2.5.0 |
| compileSdk / targetSdk / minSdk | 37.1 / 35 / 26 |
| Compose BOM | 2026.11.01 |
| Media3 (Transformer, Effect, ExoPlayer, UI) | 1.11.1 |
| Coil | 3.6.3 (`io.coil-kt.coil3:coil-compose`) |
| JDK | 17 or newer |

`compileSdk` is 37.1 because the current stable AndroidX libraries require it. `targetSdk`
stays at 35 (Android 15), so runtime behaviour is unchanged.

Open the project in Android Studio, or run `./gradlew assembleDebug` / `./gradlew testDebugUnitTest`.

## Features

- **Photos:** pick many at once with the system Photo Picker (or share them in from the Gallery), reorder by dragging or with up/down arrows, duplicate, remove with undo, reverse or shuffle.
- **Output format:** 9:16 (Reels/Shorts), 16:9 (YouTube) or 1:1 at 720p or 1080p. Photos are never stretched: *Fit* (solid bars), *Fit + Blur* (blurred backdrop) or *Fill* (even crop).
- **Durations:** global duration with 1/2/3/5 s chips, a slider and custom input, plus "Apply to all". Each photo also has its own 0.5 s stepper.
- **Auto-numbering:** on/off, 16-72 sp size, four corners, text colour, optional badge (pill) with its own colour, and 1 / #1 / 1/10 formats.
- **Bottom text:** global caption or one per photo (falls back to the global text), size, colour and a semi-transparent backdrop bar with adjustable opacity.
- **Live preview:** the editor preview is drawn by the same Canvas code as the export, with text scaled to the video resolution, so what you see is what you get.
- **Motion:** optional Ken Burns zoom/pan and fade-through-black transitions.
- **Music:** none, four built-in royalty-free loops synthesised on the phone (no files or network needed), or any MP3/AAC/WAV from storage. Short music loops, long music is trimmed at the last photo, with a 0-100% volume slider and an optional 2-second fade-out.
- **Export:** Media3 Transformer (H.264 + AAC) with a live progress bar and cancel, saved to `Movies/PhotoReelMaker` via MediaStore, then played inline with ExoPlayer.
- **Sharing:** dedicated Instagram, YouTube and Facebook buttons (direct `ACTION_SEND` to each app with a share-sheet fallback when it isn't installed), plus More/Save and Open.

## How the video is built

1. Each photo is decoded at the needed size (EXIF rotation applied) and drawn into a base frame at the output resolution. Numbers and captions are drawn into a separate transparent overlay PNG.
2. A Media3 `Composition` holds one video sequence of image items (exact per-photo durations) and, when music is chosen, a looping audio sequence. Effects per photo: `Presentation` (exact size), optional Ken Burns `MatrixTransformation`, `OverlayEffect` (text), optional fade `RgbMatrix`.
3. A composition-level audio processor applies the volume and the fade-out timed to the video's end.
4. The MP4 is copied into MediaStore and a private copy is kept for sharing through `FileProvider`.

## Project layout

```
app/src/main/java/com/reelcraft/photoreel/
├── MainActivity.kt
├── data/model/     SlideItem, VideoConfig (+ numbering, caption, audio settings), AspectRatio, ExportState
├── domain/         Durations (0.5 s rules), VideoExporter contract
├── engine/         FrameComposer, ImageDecoding, SlideEffects, VolumeFadeAudioProcessor,
│                   MusicSynthesizer, VideoStorage, ReelVideoExporter, PreviewRenderer
├── share/          ShareTargets (Instagram / YouTube / Facebook / share sheet)
└── ui/             PhotoReelApp (navigation), theme, components,
                    editor/ (EditorScreen, sections, SlideListItem, ReelViewModel),
                    export/ (PreviewAndExportScreen, VideoPlayer)
```
