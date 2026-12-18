package com.eyeshot.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eyeshot.core.data.enumOr
import com.eyeshot.domain.model.AnalysisQuality
import com.eyeshot.domain.model.DistanceUnit
import com.eyeshot.domain.model.MainsFrequency
import com.eyeshot.domain.model.UserPreferences
import com.eyeshot.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "eyeshot_prefs")

class PreferencesRepositoryImpl(private val context: Context) : PreferencesRepository {
    private object K {
        val camera = stringPreferencesKey("default_camera")
        val quality = stringPreferencesKey("analysis_quality")
        val sensitivity = floatPreferencesKey("cut_sensitivity")
        val unit = stringPreferencesKey("distance_unit")
        val voice = booleanPreferencesKey("voice_guidance")
        val screenOn = booleanPreferencesKey("keep_screen_on")
        val haptics = booleanPreferencesKey("haptics")
        val mains = stringPreferencesKey("mains")
        val sample = booleanPreferencesKey("show_sample")
        val network = booleanPreferencesKey("allow_network")
        val catalogVersion = intPreferencesKey("catalog_version")
        val demoSeeded = booleanPreferencesKey("demo_seeded")
    }

    private fun Preferences.toModel() = UserPreferences(
        defaultCameraId = this[K.camera] ?: UserPreferences().defaultCameraId,
        analysisQuality = enumOr(this[K.quality], AnalysisQuality.BALANCED),
        cutSensitivity = this[K.sensitivity] ?: 0.5f,
        distanceUnit = enumOr(this[K.unit], DistanceUnit.METERS),
        voiceGuidance = this[K.voice] ?: true,
        keepScreenOn = this[K.screenOn] ?: true,
        haptics = this[K.haptics] ?: true,
        mains = enumOr(this[K.mains], MainsFrequency.HZ_50),
        showSampleProject = this[K.sample] ?: true,
        allowNetworkDownloads = this[K.network] ?: false,
    )

    override val preferences: Flow<UserPreferences> = context.dataStore.data.map { it.toModel() }

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        context.dataStore.edit { p ->
            val n = transform(p.toModel())
            p[K.camera] = n.defaultCameraId
            p[K.quality] = n.analysisQuality.name
            p[K.sensitivity] = n.cutSensitivity
            p[K.unit] = n.distanceUnit.name
            p[K.voice] = n.voiceGuidance
            p[K.screenOn] = n.keepScreenOn
            p[K.haptics] = n.haptics
            p[K.mains] = n.mains.name
            p[K.sample] = n.showSampleProject
            p[K.network] = n.allowNetworkDownloads
        }
    }

    internal suspend fun catalogVersion(): Int = context.dataStore.data.first()[K.catalogVersion] ?: 0
    internal suspend fun setCatalogVersion(v: Int) { context.dataStore.edit { it[K.catalogVersion] = v } }
    internal suspend fun demoSeeded(): Boolean = context.dataStore.data.first()[K.demoSeeded] ?: false
    internal suspend fun setDemoSeeded(v: Boolean) { context.dataStore.edit { it[K.demoSeeded] = v } }
}
