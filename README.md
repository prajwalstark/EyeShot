# EyeShot — Your Personal Cinematic Shooting Assistant

EyeShot is an Android filmmaking assistant for the **DJI Osmo Pocket 3** and **DJI Osmo Action 5 Pro**.
It breaks down reference videos shot by shot, teaches 42 cinematic techniques offline, recommends
camera settings that respect each camera's real hardware, and guides you through recreating shots in
Shoot Mode.

| Home | Explore | Recreate | Shoot Mode |
|---|---|---|---|
| ![](docs/screenshots/01_home.png) | ![](docs/screenshots/02_explore.png) | ![](docs/screenshots/03_recreate.png) | ![](docs/screenshots/09_shoot_mode.png) |

*These screenshots come from the real app running on the JVM (Robolectric native graphics). See [docs/TESTING.md](docs/TESTING.md).*

## What it does

- **Recreate (main feature).** Import a video from the Photo Picker or Files, or paste a direct video
  link. EyeShot then runs on the phone, in a background worker:
  - finds the cuts (hard cuts, fades and dissolves);
  - picks a representative frame for each shot;
  - estimates each shot's camera movement, framing, angle, subject movement and transition, with a
    confidence score for each.

  You can split, merge or move cuts at the playhead, mark shots by hand, correct any attribute, and
  save the result as a project.
- **Honest results.**
  - Every shot carries an origin: *Detected*, *Edited by you*, *Added manually* or *Sample data*.
  - The built-in sample project is labelled as sample data everywhere it appears.
  - If analysis fails, the error is shown and no shots are made up.
  - Links to social platforms are saved as links only: they are never downloaded or analysed.
- **Web references.** Watch real film examples on [EyeCannndy](https://eyecannndy.com/),
  [Melies](https://melies.co/cinematic-techniques) and [Film Vibes](https://filmvibes.io/) in an
  in-app browser, from the site list or from any technique.
  - *Recreate this shot* matches the page to a technique and plans it for your camera: gear fit,
    settings and steps. It then opens Shoot Mode and saves the page link with the shot.
  - The clip on the page is not analysed, and the app says so. EyeCannndy and Melies are watch-only.
    A clip you download from Film Vibes can be analysed on the phone, for personal reference.
- **Compare my take.** Pick the video you recorded. EyeShot measures it on the phone and compares
  movement, speed, steadiness, framing, angle, horizon, length, exposure and colour.
  - It plays the original and your take side by side, gives a match score and lists what to change
    next time, for the camera you selected.
  - Without an analysed original clip, the take is compared with what the technique calls for, and
    the screen says so. Anything that can't be measured is marked "unclear" and is not scored.
- **Shot library.** 42 techniques: 11 movements, 8 angles, 8 framings, 7 transitions and 8 styles.
  - Each one has a looping procedural preview and an animated movement diagram.
  - Each one covers framing, subject position, step-by-step instructions, settings, common mistakes
    and difficulty.
  - The library is searchable and fully offline.
- **Shoot Mode.**
  - Three views: Reference, Ghost overlay (opacity, scale, drag offset, crop/fit) and Side by side.
  - Composition grids, an accelerometer horizon level and a live composition-match score.
  - A camera-aware guide covering position, height, distance and speed.
  - A persisted checklist, a take timer with voice "action/cut" cues, voice-read instructions and
    framing-still capture.
- **Camera settings engine.**
  - 180° shutter rule, ND first and then ISO, flicker-safe shutter speeds under 50/60 Hz mains light.
  - Slow-motion mode awareness and per-camera stabilisation and FOV advice.
  - 11 presets.
  - **Aperture is never offered as a setting.** It appears only as the fixed hardware fact (f/2.0 or f/2.8).
- **My Projects.**
  - Shot lists that you can reorder, add notes to and mark complete.
  - Saved settings, checklists and take comparison (wipe slider), with progress tracking.
  - Export to PDF, CSV or Markdown, shared through the Android share sheet.
- **Field tools.** Movement simulator with count-in, composition guide, lighting-direction guide and
  colour-palette references.
- **Camera link.**
  - **Osmo Action 5 Pro (experimental):** status and record start/stop over DJI's *published*
    Bluetooth LE protocol.
  - **Pocket 3:** manual guide mode, because DJI publishes no third-party interface for it.
  - The app is fully usable without a connected camera.
  - See [docs/DJI_INTEGRATION.md](docs/DJI_INTEGRATION.md).

## Requirements

| Tool | Version |
|---|---|
| JDK | 17 or 21 (bytecode targets Java 17) |
| Android SDK | Platform 36, Build-Tools 36.0.0 |
| Gradle | 8.14.3 (the wrapper downloads it) |
| Android Gradle Plugin / Kotlin | 8.13.2 / 2.2.21 |
| Device | Android 9 (API 28) or newer, arm64 or x86_64 |

## Build and install

1. Open the folder in Android Studio and let it sync. Or use the command line, after pointing the
   build at your SDK. Either export the variable:

   ```bash
   export ANDROID_HOME=$HOME/Android/Sdk
   ```

   or put this line in `local.properties`:

   ```
   sdk.dir=/path/to/Android/Sdk
   ```

2. Build the debug APK:

   ```bash
   ./gradlew :app:assembleDebug
   ```

   The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
3. Install it on a connected device with USB debugging enabled:

   ```bash
   ./gradlew :app:installDebug
   ```

   Or with adb:

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

### Release APK

1. Create a keystore (one time only):

   ```bash
   keytool -genkeypair -v -keystore eyeshot-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias eyeshot
   ```

2. Create `keystore.properties` in the project root. It is git-ignored.

   ```properties
   storeFile=eyeshot-release.jks
   storePassword=…
   keyAlias=eyeshot
   keyPassword=…
   ```

3. Build:

   ```bash
   ./gradlew :app:assembleRelease
   ```

   The APK is written to `app/build/outputs/apk/release/app-release.apk`. It is minified and
   resource-shrunk with R8.

   Without `keystore.properties` you get `app-release-unsigned.apk` instead. Sign it yourself with
   `apksigner`.

**APK size:** about 99 MB for release and about 170 MB for debug. Most of that is OpenCV's native
libraries for two ABIs (arm64-v8a and x86_64). If you only target phones, remove `x86_64` from
`abiFilters` in `app/build.gradle.kts` to roughly halve the size. You can also distribute an App
Bundle with `./gradlew :app:bundleRelease`.

### Build notes

- Dependencies resolve from Google Maven, then Google's official Maven Central mirror
  (`maven-central.storage-download.googleapis.com`), then Maven Central. The mirror is listed first
  because it is not rate-limited.
- If you prefer one JDK, set `org.gradle.java.home` in `gradle.properties`. The build uses no
  toolchain auto-provisioning.

## Tests

Run every test:

```bash
./gradlew testDebugUnitTest :domain:usecases:test
```

Run lint on all modules:

```bash
./gradlew lintDebug
```

See [docs/TESTING.md](docs/TESTING.md) for what each suite covers, the screenshot tests, a manual
on-device test plan, and **what has not been verified**.

## Project structure

```
app/                     Application, MainActivity, NavHost, 5-tab bottom navigation
build-logic/             Convention plugins (android library/app, compose, feature, room, serialization)
core/common              Formatting and math helpers
core/designsystem        AMOLED/amber theme, glass components, procedural shot previews, movement diagrams, grids, horizon level
core/navigation          Type-safe routes, Navigator, rememberAppGraph()
core/database            Room entities, DAOs, schema (exported to core/database/schemas)
core/media               Video import/copy, consented URL download, URL classifier, PDF export, sharing (FileProvider)
core/data                Repository implementations, DataStore prefs, offline catalogue, analysis pipeline + WorkManager worker, sample data
domain/models            Pure Kotlin models (no aperture setting exists in CameraSettings)
domain/repository        Repository interfaces + AppGraph
domain/usecases          Settings engine, exposure math, shutter angle, presets, shot guidance, shot-list export
camera/pocket3           Osmo Pocket 3 profile + rules
camera/action5pro        Osmo Action 5 Pro profile + rules
camera/integration       Device adapter layer, DJI R SDK BLE protocol (frames, CRC, commands), Osmo BLE adapter
analysis/framedetection  MediaCodec/MediaMetadataRetriever frame reading, face detection, optional LiteRT model hook, thumbnail cache
analysis/scenedetection  Frame features, twin-comparison cut/fade/dissolve detector, boundary refinement
analysis/movementanalysis Block matching + OpenCV optical flow, global-motion fit, movement/framing/angle/transition classifiers, palette, lighting, composition match
feature/*                home, explore, shotlibrary, recreate, references, shootmode, projects, settings
```

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains the layers, the data flow and the analysis
pipeline. It also notes the one deviation from the suggested structure: the added `core:data` module.

## Privacy

- Videos are analysed on the device. EyeShot has no backend and uploads nothing.
- The app uses the network for two things only:
  - downloading a direct video link you pasted, after you tick a consent box (limit 500 MB);
  - the in-app browser for the three reference sites, when you open it. Those sites see your visit as
    in any browser. Downloads there also ask first.
- Takes you compare are measured on the phone and never uploaded.
- Imported files are copied into app storage only when they can't be kept by reference. You can
  delete them with the reference.
- Camera, Bluetooth and notification permissions are requested only when a feature needs them.

## Disclaimer

EyeShot is independent and is not affiliated with or endorsed by DJI. DJI, Osmo, Pocket and Action
are trademarks of SZ DJI Technology Co., Ltd.
