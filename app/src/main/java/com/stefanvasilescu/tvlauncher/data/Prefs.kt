package com.stefanvasilescu.tvlauncher.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

private val Context.store by preferencesDataStore("launcher")

/** [dock] is null until the first run has picked defaults. */
data class Saved(
    val dock: List<String>? = null,
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
)

class Prefs(private val context: Context) {
    private val dock = stringPreferencesKey("dock")
    private val order = stringPreferencesKey("order")
    private val hidden = stringPreferencesKey("hidden")

    suspend fun read(): Saved {
        val p = context.store.data
            .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
            .first()
        return Saved(p[dock]?.split(), p[order].orEmpty().split(), p[hidden].orEmpty().split().toSet())
    }

    suspend fun write(saved: Saved) {
        context.store.edit { p ->
            saved.dock?.let { p[dock] = it.joinToString("\n") }
            p[order] = saved.order.joinToString("\n")
            p[hidden] = saved.hidden.joinToString("\n")
        }
    }

    private fun String.split() = lines().filter { it.isNotBlank() }
}
