package com.eyeshot.feature.shootmode

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eyeshot.analysis.movement.CompositionMatcher
import com.eyeshot.core.designsystem.diagram.animationKey
import com.eyeshot.domain.model.*
import com.eyeshot.domain.model.analysis.FrameSample
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.usecase.CameraSettingsEngine
import com.eyeshot.domain.usecase.ShotGuide
import com.eyeshot.domain.usecase.ShotGuidance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything Shoot Mode needs about the shot being recreated, whatever it was opened from. */
data class ShootTarget(
    val title: String,
    val subtitle: String,
    val referencePath: String?,
    val animation: AnimationKey,
    val steps: List<String>,
    val guide: ShotGuide?,
    val targetSeconds: Double,
    val itemId: Long?,
    val shot: DetectedShot?,
    val technique: ShotTechnique?,
    val isSample: Boolean,
) {
    /** False for free framing: there is nothing to overlay or compare against, so no illustration stands in for one. */
    val hasReference: Boolean get() = referencePath != null || shot != null || technique != null
}

enum class ViewMode(val label: String) { REFERENCE("Reference"), GHOST("Ghost overlay"), SIDE_BY_SIDE("Side by side") }

class ShootModeViewModel(
    private val graph: AppGraph,
    private val itemId: Long?,
    private val shotId: Long?,
    private val techniqueId: String?,
) : ViewModel() {
    private val engine = CameraSettingsEngine()
    val camera = graph.cameras.observeSelected().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val prefs = graph.preferences.preferences.stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())
    val device = graph.devices.connectionState.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DeviceConnectionState.Disconnected)

    private val _target = MutableStateFlow<ShootTarget?>(null)
    val target: StateFlow<ShootTarget?> = _target

    val lighting = MutableStateFlow(LightingCondition.OVERCAST)
    val checklist = MutableStateFlow<ShootingChecklist?>(null)

    /** Reference frame decoded once, plus its analysis-size sample for matching. */
    val referenceBitmap = MutableStateFlow<Bitmap?>(null)
    private var referenceSample: FrameSample? = null
    val match = MutableStateFlow<CompositionMatcher.Match?>(null)
    val message = MutableSharedFlow<String>(extraBufferCapacity = 4)

    init {
        viewModelScope.launch { resolve() }
    }

    private suspend fun resolve() {
        val def = camera.filterNotNull().first()
        var item: ShotListItem? = null
        var shot: DetectedShot? = null
        var technique: ShotTechnique? = null
        if (itemId != null) {
            item = graph.projects.observeItem(itemId).first()
            item?.detectedShotId?.let { shot = graph.shots.observeShot(it).first() }
            item?.techniqueId?.let { technique = graph.techniques.observe(it).first() }
        }
        if (shotId != null) shot = graph.shots.observeShot(shotId).first()
        if (techniqueId != null) technique = graph.techniques.observe(techniqueId).first()

        val s = shot
        val t = technique
        val guide = s?.let { ShotGuidance.guide(it, def) }
        val video = s?.let { graph.references.observe(it.videoId).first() }
        val target = when {
            s != null -> ShootTarget(
                title = item?.title ?: "Shot ${s.index + 1}",
                subtitle = "${s.movement.label} · ${s.framing.label} · ${s.angle.label}",
                referencePath = s.thumbnailPath ?: item?.thumbnailPath,
                animation = t?.animation ?: s.movement.animationKey(),
                steps = guide?.steps.orEmpty(), guide = guide,
                targetSeconds = guide?.recordSeconds ?: (s.durationMs / 1000.0 + 4),
                itemId = item?.id, shot = s, technique = t,
                isSample = s.origin == DataOrigin.DEMO || video?.isDemo == true,
            )
            t != null -> ShootTarget(
                title = item?.title ?: t.name, subtitle = "${t.category.label} · ${t.difficulty.label}",
                referencePath = item?.thumbnailPath, animation = t.animation, steps = t.instructions, guide = null,
                targetSeconds = (item?.targetDurationMs?.div(1000.0) ?: 6.0) + 4, itemId = item?.id, shot = null, technique = t, isSample = false,
            )
            item != null -> ShootTarget(
                title = item.title, subtitle = listOfNotNull(item.movement?.label, item.framing?.label, item.angle?.label).joinToString(" · ").ifEmpty { "Custom shot" },
                referencePath = item.thumbnailPath, animation = (item.movement ?: CameraMovement.STATIC).animationKey(),
                steps = listOf("Frame the shot as planned.", "Check horizon and focus.", "Record with 2 s of handle before and after the action."),
                guide = null, targetSeconds = (item.targetDurationMs?.div(1000.0) ?: 6.0) + 4, itemId = item.id, shot = null, technique = null, isSample = false,
            )
            else -> ShootTarget(
                title = "Free framing", subtitle = "No reference — composition aids only", referencePath = null, animation = AnimationKey.FRAME_WS,
                steps = listOf("Pick a grid that suits the subject.", "Level the horizon with the level indicator.", "Use the settings tab for exposure in your light."),
                guide = null, targetSeconds = 10.0, itemId = null, shot = null, technique = null, isSample = false,
            )
        }
        _target.value = target
        lighting.value = when {
            s?.lightingNote?.startsWith("Low-key") == true -> LightingCondition.INDOOR
            s?.lightingNote?.startsWith("High-key") == true -> LightingCondition.BRIGHT_SUN
            t?.animation == AnimationKey.STYLE_NIGHT -> LightingCondition.NIGHT_STREET
            else -> LightingCondition.OVERCAST
        }
        // Checklist: persisted per project item, otherwise generated for this session.
        if (item != null) {
            viewModelScope.launch {
                graph.projects.observeChecklist(item.id).collect { saved ->
                    checklist.value = saved ?: ShootingChecklist(title = "Before you roll", items = ShotGuidance.checklistFor(def, s))
                }
            }
        } else checklist.value = ShootingChecklist(title = "Before you roll", items = ShotGuidance.checklistFor(def, s))

        target.referencePath?.let { path ->
            withContext(Dispatchers.IO) {
                val bmp = BitmapFactory.decodeFile(path)
                referenceBitmap.value = bmp
                referenceSample = bmp?.let { FrameSampler.sample(it, FrameSampler.aspectOf(it)) }
            }
        }
    }

    fun settingsFor(def: CameraDefinition, lighting: LightingCondition, mains: MainsFrequency): CameraSettings {
        val t = target.value
        val conditions = t?.shot?.let { ShotGuidance.conditionsFor(it, lighting, mains) } ?: ShootingConditions(
            lighting = lighting,
            intent = when (t?.technique?.animation) {
                AnimationKey.STYLE_SLOWMO -> ShotIntent.SLOW_MOTION
                AnimationKey.STYLE_ACTION, AnimationKey.TR_WHIP -> ShotIntent.ACTION
                AnimationKey.STYLE_PRODUCT, AnimationKey.FRAME_MACRO, AnimationKey.FRAME_ECU -> ShotIntent.PRODUCT
                AnimationKey.STYLE_TRAVEL -> ShotIntent.VLOG
                else -> ShotIntent.CINEMATIC
            },
            movement = t?.technique?.relatedMovement, mains = mains,
        )
        return engine.recommend(def, conditions)
    }

    fun saveSettings(settings: CameraSettings) = viewModelScope.launch {
        val id = target.value?.itemId ?: return@launch
        graph.projects.saveSettings(id, settings)
        message.emit("Settings saved to the shot list")
    }

    fun toggleChecklist(index: Int) = viewModelScope.launch {
        val c = checklist.value ?: return@launch
        val updated = c.copy(items = c.items.mapIndexed { i, it -> if (i == index) it.copy(checked = !it.checked) else it })
        checklist.value = updated
        target.value?.itemId?.let { graph.projects.saveChecklist(it, updated) }
    }

    /** Compare a live preview frame with the reference (runs off the main thread). */
    suspend fun compareLive(frame: Bitmap) {
        val ref = referenceSample ?: return
        val result = withContext(Dispatchers.Default) {
            val sample = FrameSampler.sample(frame, ref.width.toFloat() / ref.height)
            CompositionMatcher.compare(ref, sample)
        }
        match.value = result
    }

    /** Scores a captured take and stores it on the project item. */
    fun onTakeCaptured(path: String) = viewModelScope.launch {
        val ref = referenceSample
        val score = withContext(Dispatchers.Default) {
            if (ref == null) null else BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = 8 })?.let { bmp ->
                val m = CompositionMatcher.compare(ref, FrameSampler.sample(bmp, ref.width.toFloat() / ref.height)); bmp.recycle(); m.score
            }
        }
        val id = target.value?.itemId
        if (id != null) graph.projects.saveTake(id, path, score ?: -1)
        message.emit(
            when {
                score != null && id != null -> "Take saved · composition match $score%"
                score != null -> "Frame captured · composition match $score% (open from a project to keep takes)"
                id != null -> "Take saved to the project"
                else -> "Frame captured"
            },
        )
    }

    fun setRecording(on: Boolean) = viewModelScope.launch {
        graph.devices.setRecording(on).onFailure { message.emit(it.message ?: "Camera didn't accept the command") }
    }
}

/** Center-crops a bitmap to [aspect] and reduces it to a small analysis sample. */
object FrameSampler {
    private const val LONG_SIDE = 160

    fun aspectOf(b: Bitmap): Float = b.width.toFloat() / b.height

    fun sample(src: Bitmap, aspect: Float): FrameSample {
        val srcAspect = src.width.toFloat() / src.height
        val (cw, ch) = if (srcAspect > aspect) (src.height * aspect).toInt() to src.height else src.width to (src.width / aspect).toInt()
        val x = (src.width - cw) / 2
        val y = (src.height - ch) / 2
        val w = if (aspect >= 1f) LONG_SIDE else (LONG_SIDE * aspect).toInt()
        val h = if (aspect >= 1f) (LONG_SIDE / aspect).toInt() else LONG_SIDE
        val cropped = Bitmap.createBitmap(src, x, y, cw.coerceAtLeast(1), ch.coerceAtLeast(1))
        val scaled = Bitmap.createScaledBitmap(cropped, w, h, true)
        val argb = if (scaled.config == Bitmap.Config.ARGB_8888) scaled else scaled.copy(Bitmap.Config.ARGB_8888, false)
        val px = IntArray(w * h)
        argb.getPixels(px, 0, w, 0, 0, w, h)
        if (cropped !== src) cropped.recycle()
        if (scaled !== cropped && scaled !== src) scaled.recycle()
        if (argb !== scaled) argb.recycle()
        return FrameSample(0L, w, h, px)
    }
}
