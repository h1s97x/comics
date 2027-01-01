package com.zenkit.comics.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zenkit.comics.domain.AppSettings
import com.zenkit.comics.domain.PageRotation
import com.zenkit.comics.domain.ReaderBackground
import com.zenkit.comics.domain.ReaderSettings
import com.zenkit.comics.domain.ReadingDirection
import com.zenkit.comics.domain.ReadingMode
import com.zenkit.comics.domain.ShelfSort
import com.zenkit.comics.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.comicsSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "comics_settings")

/** 应用与阅读设置（DataStore Preferences）：主题、书架排序与阅读页选项。 */
class SettingsStore(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<AppSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs -> read(prefs) }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setShelfSort(sort: ShelfSort) {
        dataStore.edit { it[KEY_SHELF_SORT] = sort.name }
    }

    suspend fun updateReader(transform: (ReaderSettings) -> ReaderSettings) {
        dataStore.edit { prefs ->
            val current = read(prefs).reader
            val next = transform(current)
            prefs[KEY_READING_MODE] = next.readingMode.name
            prefs[KEY_DIRECTION] = next.direction.name
            prefs[KEY_WEBTOON_GAP] = next.webtoonGap
            prefs[KEY_BACKGROUND] = next.background.name
            prefs[KEY_KEEP_SCREEN_ON] = next.keepScreenOn
            prefs[KEY_DOUBLE_PAGE_COVER] = next.doublePageCover
            prefs[KEY_BRIGHTNESS] = ReaderSettings.clampBrightness(next.brightness)
            prefs[KEY_VOLUME_KEYS] = next.volumeKeys
            prefs[KEY_PAGE_ROTATION] = next.pageRotation.name
            prefs[KEY_CROP_MARGINS] = next.cropMargins
            prefs[KEY_LANDSCAPE_DOUBLE_PAGE] = next.landscapeDoublePage
        }
    }

    private fun read(prefs: Preferences): AppSettings = AppSettings(
        themeMode = enumOrDefault(prefs[KEY_THEME_MODE], ThemeMode.SYSTEM),
        shelfSort = enumOrDefault(prefs[KEY_SHELF_SORT], ShelfSort.RECENT_READ),
        reader = ReaderSettings(
            readingMode = enumOrDefault(prefs[KEY_READING_MODE], ReadingMode.SINGLE),
            direction = enumOrDefault(prefs[KEY_DIRECTION], ReadingDirection.LTR),
            webtoonGap = prefs[KEY_WEBTOON_GAP] ?: true,
            background = enumOrDefault(prefs[KEY_BACKGROUND], ReaderBackground.BLACK),
            keepScreenOn = prefs[KEY_KEEP_SCREEN_ON] ?: true,
            doublePageCover = prefs[KEY_DOUBLE_PAGE_COVER] ?: false,
            brightness = ReaderSettings.clampBrightness(prefs[KEY_BRIGHTNESS] ?: 1f),
            volumeKeys = prefs[KEY_VOLUME_KEYS] ?: false,
            pageRotation = enumOrDefault(prefs[KEY_PAGE_ROTATION], PageRotation.NONE),
            cropMargins = prefs[KEY_CROP_MARGINS] ?: false,
            landscapeDoublePage = prefs[KEY_LANDSCAPE_DOUBLE_PAGE] ?: true,
        ),
    )

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
        raw?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_SHELF_SORT = stringPreferencesKey("shelf_sort")
        val KEY_READING_MODE = stringPreferencesKey("reading_mode")
        val KEY_DIRECTION = stringPreferencesKey("direction")
        val KEY_WEBTOON_GAP = booleanPreferencesKey("webtoon_gap")
        val KEY_BACKGROUND = stringPreferencesKey("background")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_DOUBLE_PAGE_COVER = booleanPreferencesKey("double_page_cover")
        val KEY_BRIGHTNESS = floatPreferencesKey("brightness")
        val KEY_VOLUME_KEYS = booleanPreferencesKey("volume_keys")
        val KEY_PAGE_ROTATION = stringPreferencesKey("page_rotation")
        val KEY_CROP_MARGINS = booleanPreferencesKey("crop_margins")
        val KEY_LANDSCAPE_DOUBLE_PAGE = booleanPreferencesKey("landscape_double_page")
    }
}
