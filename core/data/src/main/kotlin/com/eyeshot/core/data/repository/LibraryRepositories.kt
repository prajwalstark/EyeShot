package com.eyeshot.core.data.repository

import com.eyeshot.camera.integration.CameraCatalog
import com.eyeshot.core.data.catalog.TechniqueCatalog
import com.eyeshot.core.data.appJson
import com.eyeshot.core.data.toDomain
import com.eyeshot.core.data.toEntity
import com.eyeshot.core.database.CameraProfileEntity
import com.eyeshot.core.database.CollectionItemEntity
import com.eyeshot.core.database.EyeShotDatabase
import com.eyeshot.core.database.ShootingPresetEntity
import com.eyeshot.core.database.ShotCollectionEntity
import com.eyeshot.domain.model.*
import com.eyeshot.domain.repository.CameraRepository
import com.eyeshot.domain.repository.PreferencesRepository
import com.eyeshot.domain.repository.PresetRepository
import com.eyeshot.domain.repository.TechniqueRepository
import com.eyeshot.domain.usecase.PresetCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class TechniqueRepositoryImpl(private val db: EyeShotDatabase, private val prefs: PreferencesRepositoryImpl) : TechniqueRepository {
    private val dao = db.techniqueDao()

    /** Seeds/updates bundled content without touching user state (favourites, history). */
    suspend fun syncCatalog() {
        if (prefs.catalogVersion() >= TechniqueCatalog.VERSION) return
        val entities = TechniqueCatalog.all.map { it.toEntity() }
        dao.insertIgnore(entities)
        entities.forEach { dao.updateContent(it.id, it.name, it.category, it.summary, it.searchText, it.json) }
        prefs.setCatalogVersion(TechniqueCatalog.VERSION)
    }

    override fun observeAll(): Flow<List<ShotTechnique>> = dao.observeAll().map { l -> l.map { it.toDomain() } }
    override fun search(query: String, category: TechniqueCategory?): Flow<List<ShotTechnique>> =
        dao.search(query.trim().lowercase(), category?.name).map { l -> l.map { it.toDomain() } }
    override fun observe(id: String): Flow<ShotTechnique?> = dao.observe(id).map { it?.toDomain() }
    override fun observeRecentlyViewed(limit: Int) = dao.observeRecent(limit).map { l -> l.map { it.toDomain() } }
    override fun observeFavorites() = dao.observeFavorites().map { l -> l.map { it.toDomain() } }
    override suspend fun markViewed(id: String) = dao.markViewed(id, System.currentTimeMillis())
    override suspend fun setFavorite(id: String, favorite: Boolean) = dao.setFavorite(id, favorite)
    override fun observeCollections(): Flow<List<ShotCollection>> =
        combine(dao.observeCollections(), dao.observeCollectionItems()) { cols, items ->
            cols.map { c -> ShotCollection(c.id, c.name, items.filter { it.collectionId == c.id }.map { it.techniqueId }) }
        }
    override suspend fun createCollection(name: String): Long = dao.insertCollection(ShotCollectionEntity(name = name.trim(), createdAt = System.currentTimeMillis()))
    override suspend fun addToCollection(collectionId: Long, techniqueId: String) = dao.addToCollection(CollectionItemEntity(collectionId, techniqueId, System.currentTimeMillis()))
    override suspend fun removeFromCollection(collectionId: Long, techniqueId: String) = dao.removeFromCollection(collectionId, techniqueId)
}

class CameraRepositoryImpl(private val db: EyeShotDatabase, private val prefs: PreferencesRepository) : CameraRepository {
    suspend fun seed() {
        db.cameraDao().upsertProfiles(CameraCatalog.all.mapIndexed { i, d ->
            CameraProfileEntity(d.profile.id, d.profile.name, d.profile.manufacturer, appJson.encodeToString(CameraProfile.serializer(), d.profile), true, i)
        })
    }
    override fun definitions(): List<CameraDefinition> = CameraCatalog.all
    override fun definition(id: String): CameraDefinition? = CameraCatalog.byId(id)
    override fun observeSelected(): Flow<CameraDefinition> = prefs.preferences.map { CameraCatalog.byId(it.defaultCameraId) ?: CameraCatalog.default }
}

class PresetRepositoryImpl(private val db: EyeShotDatabase) : PresetRepository {
    suspend fun seed() {
        db.presetDao().upsert(PresetCatalog.builtIn.map {
            ShootingPresetEntity(it.id, it.name, it.description, it.lighting.name, it.intent.name, it.iconKey, true)
        })
    }
    override fun observePresets(): Flow<List<ShootingPreset>> = db.presetDao().observeAll().map { l -> l.map { it.toDomain() } }
}
