package dev.hans.gronkhtv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.ProgressStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.nav.NavState
import dev.hans.gronkhtv.nav.BrowseRoute
import dev.hans.gronkhtv.nav.CategoryVideosRoute
import dev.hans.gronkhtv.nav.CategoriesRoute
import dev.hans.gronkhtv.nav.DetailRoute
import dev.hans.gronkhtv.nav.HomeRoute
import dev.hans.gronkhtv.nav.HistoryRoute
import dev.hans.gronkhtv.nav.LoginRoute
import dev.hans.gronkhtv.nav.PlayerRoute
import dev.hans.gronkhtv.nav.Route
import dev.hans.gronkhtv.nav.SearchRoute
import dev.hans.gronkhtv.nav.SettingsRoute
import dev.hans.gronkhtv.nav.VideothekRoute
import dev.hans.gronkhtv.nav.rememberNavState
import dev.hans.gronkhtv.ui.browse.BrowseScreen
import dev.hans.gronkhtv.ui.categories.CategoriesScreen
import dev.hans.gronkhtv.ui.categories.CategoryVideosScreen
import dev.hans.gronkhtv.ui.detail.DetailScreen
import dev.hans.gronkhtv.ui.home.HomeFocusTab
import dev.hans.gronkhtv.ui.home.HomeScreen
import dev.hans.gronkhtv.ui.components.categoryTitles
import dev.hans.gronkhtv.ui.history.HistoryScreen
import dev.hans.gronkhtv.ui.login.LoginScreen
import dev.hans.gronkhtv.ui.player.PlayerScreen
import dev.hans.gronkhtv.ui.search.SearchScreen
import dev.hans.gronkhtv.ui.videothek.VideothekScreen
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun AppRoot() {
    val nav = rememberNavState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progressStore = remember { ProgressStore(context) }
    val authStore = remember { AuthStore(context) }

    // Der Nav-Host komponiert immer nur den aktuellen Screen. Damit die
    // Videothek-Filter beim Oeffnen eines Videos und Zurueck nicht verloren
    // gehen, wird ihr Saveable-Zustand fuer die Dauer des Detail-/Player-
    // Aufenthalts zwischengespeichert.
    val videothekStateHolder = rememberSaveableStateHolder()

    // Persistente Cookies an den API-Client haengen und die gespeicherte
    // Session validieren (200 = noch angemeldet; 204/401/419 = ausgeloggt).
    // Danach, sofern angemeldet, die Remote-Watch-History ins lokale
    // ProgressStore ueberfuehren (Fortsetzen-Liste cross-geraet).
    LaunchedEffect(authStore) {
        authStore.initialize()
        GronkhApi.attachCookieJar(authStore.cookieJar)
        authStore.refreshSession()
    }

    // Remote-Fortschritt holen und ins lokale ProgressStore merken. Lokal
    // weiter fortgeschrittene Eintraege werden nicht ueberschrieben - die
    // Watch-History des Servers gilt nur dann, wenn sie juenger ist als
    // der lokale Stand (offset_end > positionSec).
    fun syncWatchedRemote() {
        if (authStore.account == null) return
        scope.launch {
            runCatching {
                var page = 1
                while (page <= 3) {
                    val chunk = GronkhApi.watchedHistory(page)
                    if (chunk.data.isEmpty()) break
                    for (entry in chunk.data) {
                        val local = progressStore.get(entry.video.episode)
                        if (local == null || entry.offsetEnd > local.positionSec) {
                            progressStore.saveAsync(
                                dev.hans.gronkhtv.data.ProgressEntry(
                                    episode = entry.video.episode,
                                    uuid = entry.video.id,
                                    title = entry.video.title,
                                    thumbnail = entry.video.urls.thumbnail,
                                    positionSec = entry.offsetEnd,
                                    durationSec = entry.video.meta.duration,
                                    updatedAt = watchedCreatedAtMs(entry.createdAt),
                                    categoryTitles = entry.video.categoryTitles(),
                                )
                            )
                        }
                    }
                    if (chunk.data.size < chunk.meta.perPage || page >= chunk.meta.lastPage) break
                    page++
                }
            }
        }
    }

    // Nach App-Start (wenn die Session restauriert) die History holen.
    LaunchedEffect(authStore.account) {
        if (authStore.account != null) syncWatchedRemote()
    }

    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    Crossfade(targetState = nav.current, label = "navigation") { route ->
        when (route) {
            is HomeRoute -> HomeScreen(
                onOpenAll = { nav.push(BrowseRoute()) },
                onOpenVideothek = { nav.push(VideothekRoute) },
                onOpenSearch = { nav.push(SearchRoute) },
                onOpenCategories = { nav.push(CategoriesRoute) },
                onOpenHistory = { nav.push(HistoryRoute) },
                onOpenLogin = { nav.push(LoginRoute) },
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
                onPlayVideo = { uuid, episode, startMs -> nav.push(PlayerRoute(uuid, episode, startMs)) },
                progressStore = progressStore,
                authStore = authStore,
                // Fokus nach Rueckkehr auf den Ursprungs-Reiter: die beim
                // letzten pop() entfernte Route entspricht dem Reiter, aus
                // dem der Screen geoeffnet war. Detail/Player oeffnen direkt
                // aus dem Home-Inhalt => null, der Standard-Fokus ("Alle
                // Streams"-Pill) bleibt.
                returnFocusTab = nav.lastPopped?.let { popped ->
                    when (popped) {
                        is BrowseRoute -> HomeFocusTab.AlleStreams
                        VideothekRoute -> HomeFocusTab.Videothek
                        SearchRoute -> HomeFocusTab.Suche
                        CategoriesRoute -> HomeFocusTab.Kategorien
                        HistoryRoute -> HomeFocusTab.Verlauf
                        LoginRoute -> HomeFocusTab.Konto
                        else -> null
                    }
                },
                returnFocusVideoUuid = (nav.lastPopped as? PlayerRoute)?.uuid,
            )

            is BrowseRoute -> BrowseScreen(
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
            )

            is VideothekRoute -> videothekStateHolder.SaveableStateProvider("videothek") {
                VideothekScreen(
                    loggedIn = authStore.account != null,
                    onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
                    returnFocusVideoUuid = (nav.lastPopped as? DetailRoute)?.uuid,
                )
            }

            is HistoryRoute -> HistoryScreen(
                loggedIn = authStore.account != null,
                onOpenLogin = { nav.push(LoginRoute) },
                onPlay = { uuid, episode, startMs -> nav.push(PlayerRoute(uuid, episode, startMs)) },
                returnFocusVideoUuid = (nav.lastPopped as? PlayerRoute)?.uuid,
            )

            is SearchRoute -> SearchScreen(
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
                onOpenCategory = { slug, title -> nav.push(CategoryVideosRoute(slug, title)) },
            )

            is CategoriesRoute -> CategoriesScreen(
                onOpenCategory = { slug, title -> nav.push(CategoryVideosRoute(slug, title)) },
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
            )

            is CategoryVideosRoute -> CategoryVideosScreen(
                slug = route.slug,
                title = route.title,
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
            )

            is DetailRoute -> DetailScreen(
                uuid = route.uuid,
                progressStore = progressStore,
                onPlay = { video, startMs, _ ->
                    nav.push(PlayerRoute(video.id, video.episode, startMs))
                },
                onOpenCategory = { slug, title -> nav.push(CategoryVideosRoute(slug, title)) },
            )

            is PlayerRoute -> PlayerScreen(
                uuid = route.uuid,
                startMs = route.startMs,
                progressStore = progressStore,
                authStore = authStore,
                onExit = { nav.pop() },
            )

            // Obsolete Route (frueher Konto-Seite): kann nur noch aus einem
            // geretteten Nav-Zustand einer aelteren App-Version restauriert
            // werden; dann direkt wieder zurueck zur Home-Wurzel.
            is SettingsRoute -> LaunchedEffect(Unit) { nav.pop() }

            is LoginRoute -> LoginScreen(
                onLoggedIn = { user ->
                    scope.launch { authStore.setAccount(AuthStore.Account.fromChannel(user)) }
                    nav.pop()
                },
                onCancel = { nav.pop() },
            )
        }
    }
}

/** Backend-ISO-Zeitstempel ("2026-10-18T19:45:55.000000Z") -> epochMillis; sonst 0. */
private fun watchedCreatedAtMs(iso: String): Long = runCatching {
    val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    df.parse(iso)?.time ?: 0L
}.getOrDefault(0L)
