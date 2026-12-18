package com.eyeshot.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CameraProfileEntity::class, CameraSettingsEntity::class, ShootingPresetEntity::class,
        ReferenceVideoEntity::class, DetectedShotEntity::class, ShotTechniqueEntity::class,
        ShotCollectionEntity::class, CollectionItemEntity::class, ProjectEntity::class,
        ShotListEntity::class, ShotListItemEntity::class, ShootingChecklistEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class EyeShotDatabase : RoomDatabase() {
    abstract fun cameraDao(): CameraDao
    abstract fun presetDao(): PresetDao
    abstract fun referenceVideoDao(): ReferenceVideoDao
    abstract fun detectedShotDao(): DetectedShotDao
    abstract fun techniqueDao(): TechniqueDao
    abstract fun projectDao(): ProjectDao
    abstract fun shotListDao(): ShotListDao

    companion object {
        fun build(context: Context): EyeShotDatabase =
            Room.databaseBuilder(context.applicationContext, EyeShotDatabase::class.java, "eyeshot.db").build()
    }
}
