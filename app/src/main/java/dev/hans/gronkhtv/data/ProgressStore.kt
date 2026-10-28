package dev.hans.gronkhtv.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class ProgressEntry(
    val episode: Int,
    val uuid: String,
    val title: String,
    val thumbnail: String,
    val positionSec: Long,
    val durationSec: Long,
    val updatedAt: Long,
    val categoryTitles: List<String> = emptyList(),
) {
    val isFinished: Boolean
        get() = durationSec > 0 && positionSec >= durationSec * 95 / 100

    val isResumable: Boolean
        get() = positionSec > 30 && !isFinished
}

private val Context.watchProgressDataStore by preferencesDataStore(name = "watch_progress")

/**
 * Speichert den Wiedergabefortschritt lokal (DataStore), damit Videos
 * auf dem TV fortgesetzt werden koennen – ein Feature, das die
 * Website so nicht bietet.
 */
class ProgressStore(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }
    private val key = stringPreferencesKey("entries")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun save(entry: ProgressEntry) {
        context.watchProgressDataStore.edit { prefs ->
            val current = load(prefs[key])
            val updated = (current.filterNot { it.episode == entry.episode } + entry)
                .sortedByDescending { it.updatedAt }
                .take(50)
            prefs[key] = json.encodeToString(ListSerializer(ProgressEntry.serializer()), updated)
        }
    }

    /** Fire-and-forget Speichern (z. B. beim Verlassen des Players). */
    fun saveAsync(entry: ProgressEntry) {
        scope.launch { runCatching { save(entry) } }
    }

    suspend fun get(episode: Int): ProgressEntry? =
        all().firstOrNull { it.episode == episode }

    suspend fun remove(episode: Int) {
        context.watchProgressDataStore.edit { prefs ->
            val updated = load(prefs[key]).filterNot { it.episode == episode }
            prefs[key] = json.encodeToString(ListSerializer(ProgressEntry.serializer()), updated)
        }
    }

    suspend fun all(): List<ProgressEntry> =
        context.watchProgressDataStore.data.first().let { load(it[key]) }

    private fun load(raw: String?): List<ProgressEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ProgressEntry.serializer()), raw)
        }.getOrDefault(emptyList())
    }
}
