package dev.hans.gronkhtv.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.appSettingsDataStore by preferencesDataStore(name = "app_settings")

/**
 * Lokale App-Einstellungen (DataStore Preferences).
 *
 * scrubPreview: Sprite-Vorschau beim Spulen im Player an/aus. Die Vorschau
 * laedt pro Video ein mehrere MB grosses Sprite-Sheet; auf langsamen
 * Verbindungen/Geraeten erscheint die Zelle dann nur grau, weshalb die
 * Vorschau abschaltbar ist (Default: an).
 *
 * chapterConfirm: Bestaetigungs-Dialog vor dem Kapitelsprung. Mit Dialog
 * schlagen 3+ Kurztaps das Ziel vor und der Sprung muss mit Springen
 * bestaetigt werden; ausgestellt springt die App sofort (Default: an).
 */
class SettingsStore(private val context: Context) {

    private val scrubPreviewKey = booleanPreferencesKey("scrub_preview")
    private val chapterConfirmKey = booleanPreferencesKey("chapter_confirm")

    /** Live-Flow; ohne gespeicherten Wert ist die Vorschau aktiviert. */
    val scrubPreview: Flow<Boolean> = context.appSettingsDataStore.data
        .catch { emit(emptyPreferences()) } // korrupte Daten -> Default
        .map { prefs -> prefs[scrubPreviewKey] ?: true }

    /** Live-Flow; ohne gespeicherten Wert ist der Dialog aktiviert. */
    val chapterConfirm: Flow<Boolean> = context.appSettingsDataStore.data
        .catch { emit(emptyPreferences()) } // korrupte Daten -> Default
        .map { prefs -> prefs[chapterConfirmKey] ?: true }

    suspend fun setScrubPreview(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs -> prefs[scrubPreviewKey] = enabled }
    }

    suspend fun setChapterConfirm(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs -> prefs[chapterConfirmKey] = enabled }
    }
}
