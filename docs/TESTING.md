# Testing EyeShot

## Automated tests

Run all suites:

```bash
./gradlew testDebugUnitTest :domain:usecases:test
```

Every suite runs on the JVM. No device or emulator is needed.

| Module | Suite | What it proves |
|---|---|---|
| `domain:usecases` | `CameraSettingsEngineTest` (13) | Shutter follows 180° (24→1/50, 30→1/60, 60→1/120). ND is chosen before ISO. If the strongest ND is not enough, the shutter is raised and the user is told (Action 5 Pro in bright sun: ND32 → 1/125). Low light opens to 1/fps before pushing ISO. Flicker-safe shutter at 50/60 Hz. Slow-motion mode is flagged. The settings model has no aperture field. |
| `domain:usecases` | `ShotGuidanceTest` (5) | Distance estimates from FOV and framing. Focus warnings below minimum focus distance. Camera height per angle. Checklist generation. |
| `domain:usecases` | `WebReferencesTest` (10) | Links into the three reference sites, matching a page to a technique, and gear-fit advice. |
| `domain:usecases` | `TakeComparatorTest` (11) | Take versus original: matches, misses, opposite direction, speed, unclear readings left unscored, and suggestions that fit the selected camera and never suggest changing aperture. |
| `analysis:scenedetection` | `SceneDetectorTest` (7) | On synthetic frame sequences: hard cuts are found, pans give no false cuts, fades and dissolves are detected, segmenting works, boundaries are refined by bisection, and the sensitivity setting behaves as expected. |
| `analysis:movementanalysis` | `MovementTest` (13) + `TakeWindowTest` (5) + `ParallaxTest` (1) | Synthetic pans and tilts are classified with the correct direction (content moving right means the camera pans left), as are zoom and dolly, roll, handheld jitter, static shots and parallax versus flat pans. Also covers Hough horizon tilt, framing from face size, whip-pan transitions, palette extraction and composition matching. The scene tests run here too. `TakeWindowTest` checks that still handles before and after a move are left out when a take is measured. |
| `camera:integration` | `DjiProtocolTest` (7) + `AdvertisementFilterTest` (1) | The frame encoder reproduces **DJI's official example frame byte-for-byte**, with CRC16 0xEE57 and CRC32 0xD0E1FAF4. Also covers the decoder, stream reassembly, connection, record, mode and subscription payloads, status push parsing, and the advertisement filter (AA 08 FA). |
| `core:media` | `ReadableNameTest` (2) | Imported videos get a readable name instead of a bare media id. |
| `core:media` | `UrlClassifierTest` (3) | Platform links (YouTube, Instagram, TikTok, Vimeo and others) are classified as link-only. Direct media files are recognised, and invalid URLs are rejected. |
| `core:data` | `RepositoryIntegrationTest` (1, Robolectric) | Runs against the **real Room database and DataStore**: catalogue seeding (42 techniques), search, platform link → LINK_ONLY with no shots, direct download refused without consent, split/move/merge of cuts with correct origins and indexes, project from video, reorder, progress counts, saved settings, checklist persistence, CSV/Markdown export (and that it lists no aperture setting), preferences round-trip, and that deleting a reference removes its shots. |
| `app` | `ScreenRenderTest` (12, Robolectric + Roborazzi) | Launches the **real `MainActivity`** on the JVM with native graphics and renders Home, Explore, Recreate, Projects, Settings, technique detail, the camera settings calculator, the sample project, Shoot Mode, the sample reference breakdown, the web reference list and a take comparison (with test measurements). It also opens the Recreate sheet and checks its text, but can't draw it. It asserts that key content is present, for example that aperture is shown only as "fixed on this camera" and that sample data is labelled. PNGs are written to `docs/screenshots/`. |

There are 91 distinct tests. The last full run passed all of them.

Run lint across all modules:

```bash
./gradlew lintDebug
```

Lint reports 0 errors. The remaining warnings are mostly "newer dependency version available".

### Screenshot tests

`ScreenRenderTest` uses Robolectric `GraphicsMode.NATIVE` and Roborazzi. It records on every run
(`roborazzi.test.record=true` in `app/build.gradle.kts`), so it works as a render smoke test, not a
pixel-diff test. To turn it into a regression check, commit the PNGs. Then remove the `record`
property and run:

```bash
./gradlew :app:testDebugUnitTest -Droborazzi.test.compare=true
```

Two Robolectric limitations to know about:

- The phone camera, MediaCodec decoding and ExoPlayer are not available. So Shoot Mode shows its
  "Allow camera" fallback, and video playback is not exercised.
- Infinite animations are paused, so previews appear as single frames.

## Checked on a phone

Run by hand on a Galaxy S23 Ultra (Android 16), with a synthetic test clip made for this purpose:

- **Analysis end to end:** Photo Picker import, MediaCodec decoding, OpenCV optical flow and the
  background worker. The 4 shots of the clip were found with cuts at 3.0, 6.0 and 8.5 s, as made. The
  status ends on *Analysed*, and hard cuts are not labelled as zooms.
- **Web references:** EyeCannndy, Melies and Film Vibes load in the in-app browser. From EyeCannndy's
  Dolly page, *Recreate this shot* matched Dolly In, showed settings, added the shot to *Web
  recreations* and opened Shoot Mode.
- **Compare my take:** a take made at 0.4× the original's speed, darker, with 2 s of stillness at each
  end. It was measured at 0.4×, reported as darker (+0.9 EV suggested), and the still parts were left
  out. Both clips play side by side.
- CameraX preview and still capture in Shoot Mode.

## What has NOT been verified

1. **Accuracy on real footage.** Movement, framing and comparison results have only been checked
   against synthetic clips.
2. Downloads from Film Vibes, and analysing a clip downloaded there.
3. The `MediaMetadataRetriever` and block-matching fallbacks on a phone.
4. **Bluetooth link to Osmo Action 5 Pro.** The protocol encoding matches DJI's published example
   exactly. The scan, GATT, MTU, handshake and status flow has never been run against a camera. It
   is labelled *Experimental* in the app.
5. The consented HTTP download, PDF export and the FileProvider share sheet.
6. TextToSpeech voice guidance and haptics.
7. Release (R8-minified) behaviour. Keep rules for OpenCV, LiteRT, serialization and navigation
   routes are in `app/proguard-rules.pro`.

## Manual test plan (on a device)

Install the debug build (`./gradlew :app:installDebug`) and walk through:

1. **First launch.** Home shows the *Sample* project. On Settings › Content, turn off *Show sample
   project*. Home, Recreate and Projects should no longer show it.
2. **Import.**
   1. On Recreate, tap *Choose from gallery* and pick a 15–60 s edited clip.
   2. Allow notifications. A progress notification should appear.
   3. Leave the app. Analysis should continue in the background.
   4. Come back. Status should read *Analysed*, and the shots should match the visible cuts.
3. **Failure honesty.**
   1. Import a file that isn't a video, such as a renamed .txt. The import should be refused with a
      clear message, and no reference should be created.
   2. Import a video whose codec the phone can't decode, such as some ProRes or AV1 files on older
      phones. It should end as *Analysis failed* with the reason, no invented shots, and manual
      *Mark in/out* tools.
4. **Links.**
   1. Paste a YouTube link. It should be saved as *Link only*, with an explanation and nothing
      downloaded.
   2. Paste a direct `.mp4` URL. The consent box must be ticked before *Download & analyse* is
      enabled.
5. **Editing.** In a reference breakdown:
   1. Scrub to a missed cut and tap *Split*. Select a false cut and tap *Merge next*.
   2. Use *Move cut here*. Edited shots should show *Edited by you* or *Added manually*.
   3. Open a shot and correct the movement. The origin should change to *Edited by you*.
6. **Project.**
   1. Tap *Save as project* and reorder items.
   2. Mark one captured. The progress bar should update.
   3. Export a PDF and share it.
7. **Shoot Mode.**
   1. Open from a project item and allow the camera.
   2. Ghost overlay: adjust opacity, scale and drag. The *Match %* badge should update about once a
      second.
   3. Side by side: check it in portrait and landscape.
   4. Tick checklist items, leave and come back. The ticks should persist.
   5. Take timer: you should hear "Action" and "Cut" with voice guidance on.
   6. Capture a still. The item should get a take and a match score, and *Take comparison* should
      wipe between the two.
8. **Settings.**
   1. Camera settings calculator: switch between Pocket 3 and Action 5 Pro. Aperture must only appear
      as the fixed value.
   2. Bright sun on Action 5 Pro should recommend ND32 and a raised shutter, with a note.
   3. Change mains to 60 Hz, choose an indoor preset and enable artificial light. The shutter should
      snap to a flicker-safe value.
9. **Camera link (Action 5 Pro):**
   1. Turn the camera on and tap *Find & connect*.
   2. Approve on the camera's screen. Status should show mode, resolution, fps and battery.
   3. Start and stop recording from the app.
   4. Select Pocket 3 instead. The screen should explain manual guide mode and attempt no connection.
10. **Offline.** Turn on airplane mode. The library, technique details, simulator, guides, settings
    calculator and projects should all keep working.
