package app.unbuilt.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.settingsStore

    private object K {
        val themeMode = stringPreferencesKey("theme_mode")
        val accent = stringPreferencesKey("accent")
        val customSeed = intPreferencesKey("custom_seed")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val contrast = stringPreferencesKey("contrast")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val haptics = stringPreferencesKey("haptics")
        val unit = stringPreferencesKey("unit")
        val projection = stringPreferencesKey("projection")
        val paper = stringPreferencesKey("paper")
        val drawingStyle = stringPreferencesKey("drawing_style")
        val claudeModel = stringPreferencesKey("claude_model")
        val depth = stringPreferencesKey("depth")
        val geminiModel = stringPreferencesKey("gemini_model")
        val supabaseUrl = stringPreferencesKey("supabase_url")
        val supabaseAnonKey = stringPreferencesKey("supabase_anon_key")
        val googleClientId = stringPreferencesKey("google_client_id")
        val autoSync = booleanPreferencesKey("auto_sync")
        val wifiOnly = booleanPreferencesKey("sync_wifi_only")
        val author = stringPreferencesKey("author")
        val samplesSeeded = booleanPreferencesKey("samples_seeded")
        val lastSync = stringPreferencesKey("last_sync")
    }

    val settings: Flow<AppSettings> = store.data.map(::decode)

    private fun decode(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = SettingsCodec.themeMode(p[K.themeMode]),
            accent = SettingsCodec.accent(p[K.accent]),
            customSeed = p[K.customSeed] ?: d.customSeed,
            dynamicColor = p[K.dynamicColor] ?: d.dynamicColor,
            contrast = SettingsCodec.contrast(p[K.contrast]),
            reduceMotion = p[K.reduceMotion] ?: d.reduceMotion,
            haptics = SettingsCodec.haptics(p[K.haptics]),
            unit = SettingsCodec.unit(p[K.unit]),
            projection = SettingsCodec.projection(p[K.projection]),
            paper = SettingsCodec.paper(p[K.paper]),
            drawingStyleId = p[K.drawingStyle] ?: d.drawingStyleId,
            claudeModel = p[K.claudeModel] ?: d.claudeModel,
            depth = SettingsCodec.depth(p[K.depth]),
            geminiModel = p[K.geminiModel]?.takeIf { it.isNotBlank() } ?: d.geminiModel,
            supabaseUrl = p[K.supabaseUrl] ?: "",
            supabaseAnonKey = p[K.supabaseAnonKey] ?: "",
            googleWebClientId = p[K.googleClientId] ?: "",
            autoSync = p[K.autoSync] ?: d.autoSync,
            syncOnWifiOnly = p[K.wifiOnly] ?: d.syncOnWifiOnly,
            author = p[K.author] ?: "",
            samplesSeeded = p[K.samplesSeeded] ?: false,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { p ->
            val s = transform(decode(p))
            p[K.themeMode] = s.themeMode.name
            p[K.accent] = s.accent.name
            p[K.customSeed] = s.customSeed
            p[K.dynamicColor] = s.dynamicColor
            p[K.contrast] = s.contrast.name
            p[K.reduceMotion] = s.reduceMotion
            p[K.haptics] = s.haptics.name
            p[K.unit] = s.unit.name
            p[K.projection] = s.projection.name
            p[K.paper] = s.paper.name
            p[K.drawingStyle] = s.drawingStyleId
            p[K.claudeModel] = s.claudeModel
            p[K.depth] = s.depth.name
            p[K.geminiModel] = s.geminiModel.trim()
            p[K.supabaseUrl] = s.supabaseUrl.trim()
            p[K.supabaseAnonKey] = s.supabaseAnonKey.trim()
            p[K.googleClientId] = s.googleWebClientId.trim()
            p[K.autoSync] = s.autoSync
            p[K.wifiOnly] = s.syncOnWifiOnly
            p[K.author] = s.author
            p[K.samplesSeeded] = s.samplesSeeded
        }
    }

    /** ISO-8601 timestamp of the last successful pull from the cloud, or null. */
    suspend fun lastSync(): String? = store.data.first()[K.lastSync]

    suspend fun setLastSync(iso: String?) {
        store.edit { if (iso == null) it.remove(K.lastSync) else it[K.lastSync] = iso }
    }
}
