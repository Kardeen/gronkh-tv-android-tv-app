package dev.hans.gronkhtv.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.hans.gronkhtv.data.api.GronkhApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.encodeToString

@Serializable
sealed interface Route

@Serializable
@SerialName("home")
data object HomeRoute : Route

@Serializable
@SerialName("browse")
data class BrowseRoute(val dir: String = "desc") : Route

@Serializable
@SerialName("search")
data object SearchRoute : Route

@Serializable
@SerialName("categories")
data object CategoriesRoute : Route

/**
 * Obsolete: Frueher die "Einstellungen"-Route (Konto-Seite). Seit dem
 * Konto-Menue in der Home-Leiste unbenutzt; die Klasse bleibt registriert,
 * damit bereits gerettete Nav-Zustaende (rememberSaveable aus einer
 * aelteren App-Version, SerialName "settings") noch dekodieren koennen.
 */
@Serializable
@SerialName("settings")
data object SettingsRoute : Route

@Serializable
@SerialName("login")
data object LoginRoute : Route

@Serializable
@SerialName("videothek")
data object VideothekRoute : Route

@Serializable
@SerialName("history")
data object HistoryRoute : Route

@Serializable
@SerialName("categoryVideos")
data class CategoryVideosRoute(val slug: String, val title: String) : Route

@Serializable
@SerialName("detail")
data class DetailRoute(val uuid: String, val episode: Int) : Route

@Serializable
@SerialName("player")
data class PlayerRoute(val uuid: String, val episode: Int, val startMs: Long = 0L) : Route

class NavState(initial: Route) {

    var stack: List<Route> by mutableStateOf(listOf(initial))
        private set

    // Zuletzt per pop() entfernte Route: HomeScreen legt damit nach der
    // Rueckkehr den Fokus auf den Ursprungs-Reiter (BACK aus der Videothek
    // => Videothek-Pill statt "Alle Streams"). Nur beim App-Start bzw. aus
    // einem restaurierten Stack null - dort gilt der Standard-Fokus.
    var lastPopped: Route? by mutableStateOf(null)
        private set

    val current: Route get() = stack.last()

    fun push(route: Route) {
        lastPopped = null
        stack = stack + route
    }

    fun pop() {
        if (stack.size > 1) {
            lastPopped = stack.last()
            stack = stack.dropLast(1)
        }
    }

    companion object {
        private val format = kotlinx.serialization.json.Json

        val Saver: Saver<NavState, String> = Saver(
            save = { state -> format.encodeToString(state.stack) },
            restore = { raw ->
                val routes = format.decodeFromString<List<Route>>(raw)
                NavState(routes.first()).also { s -> routes.drop(1).forEach { s.push(it) } }
            },
        )
    }
}

@Composable
fun rememberNavState(): NavState =
    rememberSaveable(saver = NavState.Saver) { NavState(HomeRoute) }

/** Kleiner Helfer, damit die Nav-Datei die Json-Instanz der API kennt. */
@Suppress("unused")
private val jsonKeepAlive = GronkhApi.json
