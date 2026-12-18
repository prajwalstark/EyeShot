package com.eyeshot.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CameraDao {
    @Upsert suspend fun upsertProfiles(items: List<CameraProfileEntity>)
    @Query("SELECT * FROM camera_profiles ORDER BY sortOrder") fun observeProfiles(): Flow<List<CameraProfileEntity>>
    @Insert suspend fun insertSettings(item: CameraSettingsEntity): Long
    @Update suspend fun updateSettings(item: CameraSettingsEntity)
    @Query("SELECT * FROM camera_settings WHERE id = :id") suspend fun settings(id: Long): CameraSettingsEntity?
    @Query("DELETE FROM camera_settings WHERE id = :id") suspend fun deleteSettings(id: Long)
}

@Dao
interface PresetDao {
    @Upsert suspend fun upsert(items: List<ShootingPresetEntity>)
    @Query("SELECT * FROM shooting_presets ORDER BY isBuiltIn DESC, rowid") fun observeAll(): Flow<List<ShootingPresetEntity>>
}

@Dao
interface ReferenceVideoDao {
    @Insert suspend fun insert(item: ReferenceVideoEntity): Long
    @Update suspend fun update(item: ReferenceVideoEntity)
    @Query("SELECT * FROM reference_videos ORDER BY createdAt DESC") fun observeAll(): Flow<List<ReferenceVideoEntity>>
    @Query("SELECT * FROM reference_videos WHERE id = :id") fun observe(id: Long): Flow<ReferenceVideoEntity?>
    @Query("SELECT * FROM reference_videos WHERE id = :id") suspend fun get(id: Long): ReferenceVideoEntity?
    @Query("UPDATE reference_videos SET status = :status, progress = :progress, progressMessage = :message, errorMessage = :error WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, progress: Float, message: String?, error: String?)
    @Query("DELETE FROM reference_videos WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT COUNT(*) FROM reference_videos WHERE source = 'DEMO'") suspend fun demoCount(): Int
    @Query("UPDATE reference_videos SET status = 'FAILED', errorMessage = 'Analysis was interrupted. Tap Analyze to retry.' WHERE status IN ('ANALYZING','DOWNLOADING')")
    suspend fun markInterrupted()
}

@Dao
interface DetectedShotDao {
    @Insert suspend fun insertAll(items: List<DetectedShotEntity>): List<Long>
    @Insert suspend fun insert(item: DetectedShotEntity): Long
    @Update suspend fun update(item: DetectedShotEntity)
    @Update suspend fun updateAll(items: List<DetectedShotEntity>)
    @Delete suspend fun delete(item: DetectedShotEntity)
    @Query("SELECT * FROM detected_shots WHERE videoId = :videoId ORDER BY startMs") fun observeForVideo(videoId: Long): Flow<List<DetectedShotEntity>>
    @Query("SELECT * FROM detected_shots WHERE videoId = :videoId ORDER BY startMs") suspend fun forVideo(videoId: Long): List<DetectedShotEntity>
    @Query("SELECT * FROM detected_shots WHERE id = :id") fun observe(id: Long): Flow<DetectedShotEntity?>
    @Query("SELECT * FROM detected_shots WHERE id = :id") suspend fun get(id: Long): DetectedShotEntity?
    @Query("SELECT * FROM detected_shots ORDER BY updatedAt DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<DetectedShotEntity>>
    @Query("DELETE FROM detected_shots WHERE videoId = :videoId") suspend fun deleteForVideo(videoId: Long)

    @Transaction
    suspend fun replaceForVideo(videoId: Long, items: List<DetectedShotEntity>) {
        deleteForVideo(videoId)
        insertAll(items)
    }
}

@Dao
interface TechniqueDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(items: List<ShotTechniqueEntity>)
    @Query("UPDATE shot_techniques SET name = :name, category = :category, summary = :summary, searchText = :searchText, json = :json WHERE id = :id")
    suspend fun updateContent(id: String, name: String, category: String, summary: String, searchText: String, json: String)
    @Query("SELECT * FROM shot_techniques ORDER BY rowid") fun observeAll(): Flow<List<ShotTechniqueEntity>>
    @Query("SELECT * FROM shot_techniques WHERE (:category IS NULL OR category = :category) AND searchText LIKE '%' || :query || '%' ORDER BY rowid")
    fun search(query: String, category: String?): Flow<List<ShotTechniqueEntity>>
    @Query("SELECT * FROM shot_techniques WHERE id = :id") fun observe(id: String): Flow<ShotTechniqueEntity?>
    @Query("SELECT * FROM shot_techniques WHERE lastViewedAt IS NOT NULL ORDER BY lastViewedAt DESC LIMIT :limit") fun observeRecent(limit: Int): Flow<List<ShotTechniqueEntity>>
    @Query("SELECT * FROM shot_techniques WHERE isFavorite = 1 ORDER BY name") fun observeFavorites(): Flow<List<ShotTechniqueEntity>>
    @Query("UPDATE shot_techniques SET lastViewedAt = :at, viewCount = viewCount + 1 WHERE id = :id") suspend fun markViewed(id: String, at: Long)
    @Query("UPDATE shot_techniques SET isFavorite = :fav WHERE id = :id") suspend fun setFavorite(id: String, fav: Boolean)

    @Insert suspend fun insertCollection(c: ShotCollectionEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addToCollection(item: CollectionItemEntity)
    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND techniqueId = :techniqueId") suspend fun removeFromCollection(collectionId: Long, techniqueId: String)
    @Query("SELECT * FROM shot_collections ORDER BY createdAt") fun observeCollections(): Flow<List<ShotCollectionEntity>>
    @Query("SELECT * FROM collection_items ORDER BY addedAt") fun observeCollectionItems(): Flow<List<CollectionItemEntity>>
}

@Dao
interface ProjectDao {
    @Insert suspend fun insert(p: ProjectEntity): Long
    @Update suspend fun update(p: ProjectEntity)
    @Query("DELETE FROM projects WHERE id = :id") suspend fun delete(id: Long)
    @Query("SELECT * FROM projects WHERE id = :id") suspend fun get(id: Long): ProjectEntity?

    @Query("""
        SELECT p.*, 
          (SELECT COUNT(*) FROM shot_list_items i JOIN shot_lists l ON i.shotListId = l.id WHERE l.projectId = p.id) AS totalItems,
          (SELECT COUNT(*) FROM shot_list_items i JOIN shot_lists l ON i.shotListId = l.id WHERE l.projectId = p.id AND i.completed = 1) AS completedItems
        FROM projects p ORDER BY p.updatedAt DESC
    """)
    fun observeAll(): Flow<List<ProjectWithCounts>>

    @Query("""
        SELECT p.*, 
          (SELECT COUNT(*) FROM shot_list_items i JOIN shot_lists l ON i.shotListId = l.id WHERE l.projectId = p.id) AS totalItems,
          (SELECT COUNT(*) FROM shot_list_items i JOIN shot_lists l ON i.shotListId = l.id WHERE l.projectId = p.id AND i.completed = 1) AS completedItems
        FROM projects p WHERE p.id = :id
    """)
    fun observe(id: Long): Flow<ProjectWithCounts?>

    @Query("UPDATE projects SET updatedAt = :at WHERE id = :id") suspend fun touch(id: Long, at: Long)
}

@Dao
interface ShotListDao {
    @Insert suspend fun insertList(l: ShotListEntity): Long
    @Query("DELETE FROM shot_lists WHERE id = :id") suspend fun deleteList(id: Long)
    @Query("SELECT * FROM shot_lists WHERE projectId = :projectId ORDER BY createdAt") fun observeLists(projectId: Long): Flow<List<ShotListEntity>>
    @Query("SELECT * FROM shot_lists WHERE projectId = :projectId ORDER BY createdAt") suspend fun lists(projectId: Long): List<ShotListEntity>
    @Query("SELECT * FROM shot_lists WHERE id = :id") suspend fun list(id: Long): ShotListEntity?

    @Insert suspend fun insertItem(i: ShotListItemEntity): Long
    @Insert suspend fun insertItems(i: List<ShotListItemEntity>)
    @Update suspend fun updateItem(i: ShotListItemEntity)
    @Update suspend fun updateItems(i: List<ShotListItemEntity>)
    @Query("DELETE FROM shot_list_items WHERE id = :id") suspend fun deleteItem(id: Long)
    @Query("SELECT * FROM shot_list_items WHERE id = :id") suspend fun item(id: Long): ShotListItemEntity?
    @Query("SELECT * FROM shot_list_items WHERE id = :id") fun observeItem(id: Long): Flow<ShotListItemEntity?>
    @Query("SELECT i.* FROM shot_list_items i JOIN shot_lists l ON i.shotListId = l.id WHERE l.projectId = :projectId ORDER BY i.position")
    fun observeItemsForProject(projectId: Long): Flow<List<ShotListItemEntity>>
    @Query("SELECT * FROM shot_list_items WHERE shotListId = :listId ORDER BY position") suspend fun items(listId: Long): List<ShotListItemEntity>
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM shot_list_items WHERE shotListId = :listId") suspend fun nextPosition(listId: Long): Int

    @Query("SELECT * FROM shooting_checklists WHERE shotListItemId = :itemId") fun observeChecklist(itemId: Long): Flow<ShootingChecklistEntity?>
    @Upsert suspend fun upsertChecklist(c: ShootingChecklistEntity)
    @Query("SELECT * FROM shooting_checklists WHERE shotListItemId = :itemId") suspend fun checklist(itemId: Long): ShootingChecklistEntity?
}
