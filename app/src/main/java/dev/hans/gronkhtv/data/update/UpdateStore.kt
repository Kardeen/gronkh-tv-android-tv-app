package dev.hans.gronkhtv.data.update

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.updateStateDataStore by preferencesDataStore(name = "update_state")

/**
 * Merkt sich, wann zuletzt nach einem Update gesucht wurde, damit die App
 * nicht bei jedem Start GitHub anfragt (unauthentifiziert nur 60 Anfragen/h).
 */
class UpdateStore(private val context: Context) {

    private val lastCheckKey = longPreferencesKey("last_check_ms")

    suspend fun lastCheckMs(): Long =
        context.updateStateDataStore.data.first()[lastCheckKey] ?: 0L

    suspend fun markChecked(millis: Long) {
        context.updateStateDataStore.edit { it[lastCheckKey] = millis }
    }

    companion object {
        const val SIX_HOURS: Long = 6 * 60 * 60 * 1000L

        /** Erster Start (0) prueft immer; danach erst nach Ablauf des Intervalls. */
        fun shouldCheck(
            lastCheckMs: Long,
            nowMs: Long,
            intervalMs: Long = SIX_HOURS,
        ): Boolean = lastCheckMs <= 0L || nowMs - lastCheckMs >= intervalMs
    }
}
