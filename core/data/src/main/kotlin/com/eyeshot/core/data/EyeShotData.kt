package com.eyeshot.core.data

import android.content.Context
import com.eyeshot.analysis.frames.ThumbnailStore
import com.eyeshot.camera.integration.DeviceIntegrationManager
import com.eyeshot.core.data.analysis.ReferenceAnalyzer
import com.eyeshot.core.data.repository.*
import com.eyeshot.core.database.EyeShotDatabase
import com.eyeshot.core.media.ShareUtils
import com.eyeshot.core.media.VideoImporter
import com.eyeshot.domain.repository.AppGraph
import com.eyeshot.domain.repository.StorageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Manual dependency container (one per process). */
class EyeShotData private constructor(context: Context) : AppGraph {
    private val app = context.applicationContext
    internal val db = EyeShotDatabase.build(app)
    internal val thumbnailStore = ThumbnailStore(app)
    internal val importer = VideoImporter(app)
    private val prefsImpl = PreferencesRepositoryImpl(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val preferences = prefsImpl
    override val techniques = TechniqueRepositoryImpl(db, prefsImpl)
    override val cameras = CameraRepositoryImpl(db, prefsImpl)
    override val presets = PresetRepositoryImpl(db)
    override val references = ReferenceVideoRepositoryImpl(app, db, importer, thumbnailStore)
    override val shots = ShotRepositoryImpl(app, db, thumbnailStore)
    override val projects = ProjectRepositoryImpl(app, db)
    override val devices = DeviceIntegrationManager(app)
    override val comparisons = ComparisonRepositoryImpl(app, importer, thumbnailStore, prefsImpl)
    override val storage: StorageRepository = object : StorageRepository {
        override suspend fun cacheSizeBytes(): Long = withContext(Dispatchers.IO) {
            thumbnailStore.sizeBytes() + importer.importsSizeBytes() + app.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }
        override suspend fun clearCaches(): Long = withContext(Dispatchers.IO) {
            // Only disposable caches: image cache + old exports. Saved thumbnails/imports belong to projects.
            val before = app.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } +
                ShareUtils.exportsDir(app).walkTopDown().filter { it.isFile }.sumOf { it.length() }
            app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            ShareUtils.exportsDir(app).listFiles()?.forEach { it.deleteRecursively() }
            before
        }
    }
    internal val analyzer = ReferenceAnalyzer(app, db, thumbnailStore, prefsImpl)

    init {
        scope.launch {
            techniques.syncCatalog()
            cameras.seed()
            presets.seed()
            prefsImpl.preferences.distinctUntilChangedBy { it.showSampleProject }.collect { p ->
                if (p.showSampleProject) {
                    if (!prefsImpl.demoSeeded()) { SampleData.seed(db, projects); prefsImpl.setDemoSeeded(true) }
                } else {
                    SampleData.remove(db); prefsImpl.setDemoSeeded(false)
                }
            }
        }
    }

    companion object {
        // Holds only the Application context, which lives as long as the process.
        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile private var instance: EyeShotData? = null
        fun get(context: Context): EyeShotData = instance ?: synchronized(this) {
            instance ?: EyeShotData(context).also { instance = it }
        }
    }
}
