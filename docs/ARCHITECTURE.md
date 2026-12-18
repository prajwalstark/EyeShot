# Architecture

## Layers

```
 presentation   app · feature/* · core/designsystem · core/navigation
                        │ (ViewModels collect Flows from AppGraph)
 domain         domain/models · domain/repository (interfaces) · domain/usecases (pure Kotlin logic)
                        │ implemented by
 data           core/data (repositories, DataStore, catalogue, worker) · core/database (Room) · core/media
                        │ uses
 media analysis analysis/framedetection · analysis/scenedetection · analysis/movementanalysis
 camera         camera/pocket3 · camera/action5pro · camera/integration (adapters + DJI BLE protocol)
```

- **Features never see Room, WorkManager or BLE.** They depend only on `domain:*` and receive the
  `AppGraph` through `rememberAppGraph()`. `EyeShotApp` implements `AppGraphProvider`, and the
  graph's implementation is `core:data`'s `EyeShotData`.
- **DI is manual.** A single `AppGraph` interface holds the nine repositories. This keeps the build
  free of annotation processors other than Room's KSP.
- **Convention plugins.** All Gradle configuration lives in `build-logic`. Module build files are a
  few lines each.

**Deviation from the suggested structure.** An extra `core:data` module holds the repository
implementations, the DataStore preferences, the offline catalogue, the analysis pipeline and the
`AnalysisWorker`. Without it, these would have to live in `app` (making it a large mixed module) or
in `core:database` (making it depend on analysis and media code).

## Data

- **Room (`eyeshot.db`, schema v1, exported).** Tables: `CameraProfile`, `CameraSettings`,
  `ShootingPreset`, `ReferenceVideo`, `DetectedShot` (cascade on video delete), `ShotTechnique`,
  `ShotCollection` with its items, `Project`, `ShotList`, `ShotListItem`, and `ShootingChecklist`
  (one per item).
  - Complex values such as settings, motion statistics, palettes and checklist items are stored as
    JSON through kotlinx-serialization.
- **DataStore (`eyeshot_prefs`).** Holds the default camera, analysis quality, cut sensitivity,
  units, mains frequency, voice/haptics/keep-screen-on, the sample-project switch, and the
  catalogue version.
- **Offline catalogue.** `TechniqueCatalog` (42 techniques) is code. It is synced into Room when
  `TechniqueCatalog.VERSION` changes, keeping the user's favourites and view history.
- **Sample data.** Optional and stored with `ReferenceSource.DEMO`. Its shots use
  `DataOrigin.DEMO`, and the UI flags every place they appear. Turning the setting off deletes the
  sample data.

## Reference analysis pipeline

`ReferenceVideoRepository.importLocal` does three things:

1. Takes a persistable URI permission, or copies the file if that isn't possible (up to 300 MB).
2. Probes the file with `MediaExtractor` and saves a poster frame.
3. Enqueues `AnalysisWorker` as unique work `analysis-<id>`. The worker runs in the foreground with
   a `dataSync` notification.

`ReferenceAnalyzer.analyze` then runs these stages. Progress is reported to Room, so the UI follows
along live.

1. **Sampling.** Sequential `MediaCodec` decode reads YUV_420_888 planes. Each frame is downscaled
   directly to about 160 px on its long side and rotated according to the metadata. Full-resolution
   frames are never kept in memory. Fast, Balanced and Precise quality sample 2, 4 and 8 frames per
   second. If MediaCodec fails, `MediaMetadataRetriever` is used instead.
2. **Cut detection.**
   - For each frame pair, an HSV histogram distance and a pixel difference are combined:
     0.6·histogram + 0.4·pixel.
   - A twin-comparison detector with an adaptive threshold finds hard cuts. It also detects
     gradual dissolves by accumulating difference, and fades from runs of near-black frames.
   - Shots shorter than 400 ms are not allowed.
   - Each cut is then refined by bisection, using frames fetched at exact timestamps.
3. **Per shot.**
   - **Global motion.** OpenCV Lucas–Kanade optical flow when the native library loads, otherwise a
     pyramid SAD block matcher. A weighted least-squares fit (with outlier rejection) gives
     translation, scale and roll.
   - **Classification.** From the fitted motion, the shot is classified as static, pan, tilt,
     dolly/zoom, roll, handheld, parallax or tracking. Each result gets a confidence score (capped
     at 0.9) and lists alternatives.
   - **Framing.** Estimated from face size (`android.media.FaceDetector`). An optional
     `assets/models/shot_scale.tflite` model is used if present; none is shipped. With no face, the
     framing gets a low-confidence guess or `UNKNOWN`.
   - **Angle.** From the Hough horizon tilt and the horizon's position in the frame.
   - **Transition.** One of cut, fade, dissolve, whip pan, zoom, movement cut or match cut.
   - **Look.** A k-means colour palette and a lighting key/direction note.
   - **Thumbnail.** Cached in `files/thumbnails/v<id>`.
4. **Result.** Shots are written in one transaction. `analysisEngine` records which engines ran.
   Any exception marks the video `FAILED` with its message, and no shots are fabricated.
   Cancelling marks it `CANCELLED`.

## Camera settings engine (`domain/usecases/CameraSettingsEngine`)

The inputs are a `CameraDefinition` and `ShootingConditions`: light (EV100), intent, movement,
framing, mains frequency and whether the user will grade.

1. **Frame rate.** The intent sets it: 24, 30, 60, or the highest slow-motion rate. It is snapped to
   a rate the chosen mode supports.
2. **Shutter.** Target is a 180° shutter angle.
3. **ND filter.** Chosen to bring the required ISO into range, preferring not to over-filter.
4. **Remaining exposure.** If the scene is still more than 0.4 stops over with the strongest ND, the
   shutter is raised and a note explains why. In low light, the shutter opens to 1/fps before ISO
   goes above the camera's clean ceiling.
5. **Flicker.** Under artificial light, the shutter snaps to mains-safe values.
6. **Camera rules.** Stabilisation, FOV, focus and colour-profile advice come from each camera's
   `CameraRules`.

`CameraSettings` has **no aperture field**. Aperture exists only as `CameraProfile.fixedAperture`,
a read-only spec used in the exposure maths.

## Navigation and UI

- **Routes.** Type-safe `@Serializable` routes are defined in `core:navigation`. Each feature
  contributes a `NavGraphBuilder` extension. `MainActivity` hosts a five-tab bottom bar and
  per-tab saved state.
- **Theme.** AMOLED black with amber accents and frosted "glass" cards.
- **Procedural visuals.** `ShotPreview` (what the camera sees) and `MovementDiagram` (plan or side
  view of the camera path) are drawn on Canvas. They need no video assets, work offline and are
  driven by `AnimationKey`.
