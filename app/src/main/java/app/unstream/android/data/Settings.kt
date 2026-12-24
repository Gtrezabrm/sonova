package app.unstream.android.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.unstream.android.core.AppLanguage
import app.unstream.android.core.AppSettings
import app.unstream.android.core.Quality
import app.unstream.android.core.SettingsStore
import app.unstream.android.core.ThemeMode
import app.unstream.android.core.ThemePalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

class SettingsStoreImpl(context: Context) : SettingsStore {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Synchronous mirror of the last known settings, so the first frame
    // already has the right language, direction and theme instead of
    // flashing defaults while DataStore loads.
    private val mirror = appContext.getSharedPreferences("settings_mirror", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(
        AppSettings(
            language = enumOrDefault(mirror.getString("language", null), AppLanguage.EN),
            theme = enumOrDefault(mirror.getString("theme", null), ThemeMode.SYSTEM),
            quality = enumOrDefault(mirror.getString("quality", null), Quality.K192),
            blueAccent = mirror.getBoolean("blue_accent", false),
            palette = paletteOrMigrated(mirror.getString("palette", null), mirror.getBoolean("blue_accent", false)),
            offlineMode = mirror.getBoolean("offline_mode", false),
        ),
    )
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    /** Serializes edits so concurrent changes cannot overwrite each other. */
    private val editMutex = Mutex()

    init {
        scope.launch {
            // A DataStore read failure retries instead of freezing settings
            // at whatever value they had.
            while (true) {
                try {
                    appContext.settingsDataStore.data
                        .catch { throw it }
                        .collect { prefs ->
                            // An edit in flight wins; DataStore emits
                            // again once it lands.
                            if (editMutex.isLocked) return@collect
                            val loaded = AppSettings(
                                language = enumOrDefault(prefs[KEY_LANGUAGE], AppLanguage.EN),
                                theme = enumOrDefault(prefs[KEY_THEME], ThemeMode.SYSTEM),
                                quality = enumOrDefault(prefs[KEY_QUALITY], Quality.K192),
                                blueAccent = prefs[KEY_BLUE_ACCENT] ?: false,
                                palette = paletteOrMigrated(prefs[KEY_PALETTE], prefs[KEY_BLUE_ACCENT] ?: false),
                                offlineMode = prefs[KEY_OFFLINE] ?: false,
                            )
                            _settings.value = loaded
                            writeMirror(loaded)
                        }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    delay(2000)
                }
            }
        }
    }

    private fun writeMirror(value: AppSettings) {
        mirror.edit()
            .putString("language", value.language.name)
            .putString("theme", value.theme.name)
            .putString("quality", value.quality.name)
            .putBoolean("blue_accent", value.blueAccent)
            .putString("palette", value.palette.name)
            .putBoolean("offline_mode", value.offlineMode)
            .apply()
    }

    private suspend fun update(
        transform: (AppSettings) -> AppSettings,
        edit: suspend (androidx.datastore.preferences.core.MutablePreferences) -> Unit,
    ) {
        editMutex.withLock {
            val previous = _settings.value
            val next = transform(previous)
            _settings.value = next
            try {
                appContext.settingsDataStore.edit { edit(it) }
                writeMirror(next)
            } catch (e: Exception) {
                // Roll the optimistic value back: memory must not claim a
                // setting that never reached disk.
                _settings.value = previous
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }

    override suspend fun setLanguage(language: AppLanguage) =
        update({ it.copy(language = language) }) { it[KEY_LANGUAGE] = language.name }

    override suspend fun setTheme(theme: ThemeMode) =
        update({ it.copy(theme = theme) }) { it[KEY_THEME] = theme.name }

    override suspend fun setQuality(quality: Quality) =
        update({ it.copy(quality = quality) }) { it[KEY_QUALITY] = quality.name }

    override suspend fun setBlueAccent(on: Boolean) =
        update({ it.copy(blueAccent = on) }) { it[KEY_BLUE_ACCENT] = on }

    override suspend fun setPalette(palette: ThemePalette) =
        update({ it.copy(palette = palette, blueAccent = palette == ThemePalette.OCEAN_SAPPHIRE) }) {
            it[KEY_PALETTE] = palette.name
            it[KEY_BLUE_ACCENT] = palette == ThemePalette.OCEAN_SAPPHIRE
        }

    override suspend fun setOfflineMode(on: Boolean) =
        update({ it.copy(offlineMode = on) }) { it[KEY_OFFLINE] = on }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    /** Old blue accent users land on Ocean Sapphire, everyone else
     *  gets the new Midnight Gold default. */
    private fun paletteOrMigrated(name: String?, blueAccent: Boolean): ThemePalette =
        enumValues<ThemePalette>().firstOrNull { it.name == name }
            ?: if (blueAccent) ThemePalette.OCEAN_SAPPHIRE else ThemePalette.MIDNIGHT_GOLD

    private companion object {
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_THEME = stringPreferencesKey("theme")
        val KEY_QUALITY = stringPreferencesKey("quality")
        val KEY_BLUE_ACCENT = booleanPreferencesKey("blue_accent")
        val KEY_PALETTE = stringPreferencesKey("palette")
        val KEY_OFFLINE = booleanPreferencesKey("offline_mode")
    }
}
