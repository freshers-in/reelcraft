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
| compileSdk / targetSdk / minSdk | 37 / 35 / 26 |
| Compose BOM | 2026.11.01 |
| Media3 (Transformer, Effect, ExoPlayer, UI) | 1.11.1 |
| Coil | 3.6.3 (`io.coil-kt.coil3:coil-compose`) |
| JDK | 17 or newer |

`compileSdk` is 37 because the current stable AndroidX libraries require it. `targetSdk`
stays at 35 (Android 15), so runtime behaviour is unchanged.

Open the project in Android Studio, or run `./gradlew assembleDebug` / `./gradlew testDebugUnitTest`.

## Project layout

```
app/src/main/java/com/reelcraft/photoreel/
├── data/model/     SlideItem, VideoConfig (+ numbering, caption, audio settings), AspectRatio, ExportState
├── domain/         Durations (0.5 s step rules), VideoExporter contract
└── ui/editor/      ReelViewModel + EditorUiState
```

## Status

- [x] Step 1: Gradle, version catalog, manifest, FileProvider
- [x] Step 2: Data models and ViewModel
- [ ] Step 3: Frame preparation and Media3 Transformer engine
- [ ] Step 4: Compose screens and MainActivity
