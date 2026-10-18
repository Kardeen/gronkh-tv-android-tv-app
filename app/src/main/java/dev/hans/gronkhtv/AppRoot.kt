package dev.hans.gronkhtv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import dev.hans.gronkhtv.data.AuthStore
import dev.hans.gronkhtv.data.ProgressStore
import dev.hans.gronkhtv.data.SettingsStore
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.nav.NavState
import dev.hans.gronkhtv.nav.BrowseRoute
import dev.hans.gronkhtv.nav.CategoryVideosRoute
import dev.hans.gronkhtv.nav.CategoriesRoute
import dev.hans.gronkhtv.nav.DetailRoute
import dev.hans.gronkhtv.nav.HomeRoute
import dev.hans.gronkhtv.nav.LoginRoute
import dev.hans.gronkhtv.nav.PlayerRoute
import dev.hans.gronkhtv.nav.Route
import dev.hans.gronkhtv.nav.SearchRoute
import dev.hans.gronkhtv.nav.SettingsRoute
import dev.hans.gronkhtv.nav.rememberNavState
import dev.hans.gronkhtv.ui.browse.BrowseScreen
import dev.hans.gronkhtv.ui.categories.CategoriesScreen
import dev.hans.gronkhtv.ui.categories.CategoryVideosScreen
import dev.hans.gronkhtv.ui.detail.DetailScreen
import dev.hans.gronkhtv.ui.home.HomeScreen
import dev.hans.gronkhtv.ui.login.LoginScreen
import dev.hans.gronkhtv.ui.player.PlayerScreen
import dev.hans.gronkhtv.ui.search.SearchScreen
import dev.hans.gronkhtv.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

@Composable
fun AppRoot() {
    val nav = rememberNavState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val progressStore = remember { ProgressStore(context) }
    val settingsStore = remember { SettingsStore(context) }
    val authStore = remember { AuthStore(context) }

    // Persistente Cookies an den API-Client haengen und die gespeicherte
    // Session validieren (200 = noch angemeldet; 204/401/419 = ausgeloggt).
    remember { GronkhApi.attachCookieJar(authStore.cookieJar); true }
    LaunchedEffect(Unit) { authStore.refreshSession() }

    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    Crossfade(targetState = nav.current, label = "navigation") { route ->
        when (route) {
            is HomeRoute -> HomeScreen(
                onOpenAll = { nav.push(BrowseRoute()) },
                onOpenSearch = { nav.push(SearchRoute) },
                onOpenCategories = { nav.push(CategoriesRoute) },
                onOpenSettings = { nav.push(SettingsRoute) },
                onOpenLogin = { nav.push(LoginRoute) },
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
                onPlayVideo = { uuid, episode, startMs -> nav.push(PlayerRoute(uuid, episode, startMs)) },
                progressStore = progressStore,
                authStore = authStore,
            )

            is BrowseRoute -> BrowseScreen(
                onOpenVideo = { video -> nav.push(DetailRoute(video.id, video.episode)) },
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
                settingsStore = settingsStore,
                onExit = { nav.pop() },
            )

            is SettingsRoute -> SettingsScreen(
                settingsStore = settingsStore,
                authStore = authStore,
                onOpenLogin = { nav.push(LoginRoute) },
            )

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
